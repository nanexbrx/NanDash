package com.goldendash.launcher;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.location.Location;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.TextureView;

/**
 * Peta hidup di posisi mobil: 3D dari belakang mobil, atau datar dari atas dengan jalur biru sampai belokan
 * berikutnya saat navigasi aktif. Digambar di thread sendiri dengan resolusi yang diturunkan, hanya selama terlihat.
 * GPS datang sekali sedetik; di antaranya posisi diteruskan searah jalan dengan kecepatan terakhir.
 */
final class CityView extends TextureView implements TextureView.SurfaceTextureListener, CityTiles.Listener {
    interface Fail {
        /** GPU tidak sanggup atau drivernya bermasalah: ganti dengan peta biasa. Dipanggil di thread UI. */
        void onMapFailed(String why);
    }

    /** Salinan keadaan untuk thread gambar; tidak pernah diubah setelah dikirim. */
    private static final class State {
        CityMesh mesh;
        /** Posisi dalam koordinat tile. */
        double x, y;
        float dirX, dirZ, speed, heading;
        long at;
        boolean gps, flat, nav, night;
        float[] route;
        float turn;
    }

    private static double baseX = Double.NaN, baseY;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Fail fail;
    private final int bufW, bufH;
    private final long step;
    private final boolean alwaysFlat;
    private volatile State state = new State();
    private volatile boolean running;
    private HandlerThread thread;
    private Handler gl;

    private Location loc;
    private float bearing = Float.NaN;
    private boolean nav;
    private String navText, navRoad;

    // Milik thread gambar.
    private GlSurface surface;
    private CityRenderer renderer;
    private CityMesh drawn;
    private final CityRenderer.Frame frame = new CityRenderer.Frame();
    private double carX = Double.NaN, carY;
    private float head = Float.NaN;
    private int slow, frames;
    private float rise;
    private long looked, free;

    CityView(Context c, boolean flat, Fail f) {
        super(c);
        fail = f;
        alwaysFlat = flat;
        boolean fast = Health.glMs(c) <= Health.GL_FAST;
        bufW = fast ? 604 : 452;
        bufH = fast ? 428 : 321;
        step = fast ? 33 : 50;
        setOpaque(true);
        setSurfaceTextureListener(this);
    }

    // --- Masukan (thread UI) ---

    void setLocation(Location l) {
        loc = l;
        if (l != null) {
            if (l.hasBearing() && l.getSpeed() > 1f) bearing = (float) Math.toRadians(l.getBearing());
            CityTiles.get(getContext()).near(l.getLatitude(), l.getLongitude(), bearing);
        }
        push();
    }

    /** text: jarak ("240 m"), road: petunjuk ("Belok kiri ke Jalan Pandanaran"). */
    void setNav(boolean on, String text, String road) {
        nav = on;
        navText = text;
        navRoad = road;
        push();
    }

    @Override public void onCity(CityMesh m) {
        push();
    }

    private void push() {
        State s = new State();
        s.mesh = CityTiles.get(getContext()).mesh();
        s.night = Ui.dark;
        s.nav = nav;
        s.flat = nav || alwaysFlat;
        s.at = SystemClock.uptimeMillis();
        if (loc != null) {
            s.gps = true;
            s.x = CityMesh.tileX(loc.getLongitude());
            s.y = CityMesh.tileY(loc.getLatitude());
            float b = Float.isNaN(bearing) ? 0 : bearing;
            s.dirX = (float) Math.sin(b);
            s.dirZ = (float) -Math.cos(b);
            s.speed = loc.hasSpeed() ? loc.getSpeed() : 0;
            CityMesh m = s.mesh;
            if (m != null) {
                RoadGraph.Match k = m.graph.match((float) (s.x - m.cx) * m.scale, (float) (s.y - m.cy) * m.scale, bearing);
                if (k != null) {
                    s.x = m.cx + k.x / m.scale;
                    s.y = m.cy + k.z / m.scale;
                    s.dirX = k.dirX;
                    s.dirZ = k.dirZ;
                    if (nav) route(s, m, k);
                }
            }
            s.heading = (float) Math.atan2(s.dirX, -s.dirZ);
        }
        state = s;
    }

    private void route(State s, CityMesh m, RoadGraph.Match k) {
        float d = RoadGraph.meters(navText);
        if (d < 0 || d > 3000) return;
        RoadGraph.Path p = m.graph.path(k, d, navRoad, RoadGraph.side(navRoad), 60);
        // Belokannya tidak ketemu di peta: sorot hanya bagian dekat yang pasti lurus.
        if (!p.found) p = m.graph.path(k, Math.min(d, 120), null, 0, 30);
        if (p.pts.length < 4) return;
        s.route = p.pts;
        s.turn = p.turn;
    }

    // --- Permukaan dan putaran gambar ---

    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        running = v;
        if (gl != null) {
            gl.removeCallbacks(draw);
            if (v) gl.post(draw);
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        CityTiles.get(getContext()).add(this);
    }

    @Override protected void onDetachedFromWindow() {
        CityTiles.get(getContext()).remove(this);
        super.onDetachedFromWindow();
    }

    @Override public void onSurfaceTextureAvailable(final SurfaceTexture st, int w, int h) {
        st.setDefaultBufferSize(bufW, bufH);
        thread = new HandlerThread("map-gl");
        thread.start();
        gl = new Handler(thread.getLooper());
        gl.post(() -> {
            try {
                surface = new GlSurface(st, bufW, bufH);
                renderer = new CityRenderer();
                renderer.init();
                drawn = null;
            } catch (RuntimeException e) {
                broken(e);
            }
        });
        running = isShown();
        gl.post(draw);
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
        st.setDefaultBufferSize(bufW, bufH);
    }

    @Override public boolean onSurfaceTextureDestroyed(final SurfaceTexture st) {
        final HandlerThread t = thread;
        running = false;
        if (gl != null) {
            gl.removeCallbacksAndMessages(null);
            // SurfaceTexture dilepas setelah thread gambar benar-benar selesai memakainya.
            gl.post(() -> {
                if (surface != null) surface.release();
                surface = null;
                renderer = null;
                st.release();
                t.quitSafely();
            });
        }
        gl = null;
        thread = null;
        return false;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture st) { }

    private void broken(RuntimeException e) {
        android.util.Log.w("GoldenDash", "peta", e);
        running = false;
        if (surface != null) surface.release();
        surface = null;
        renderer = null;
        ui.post(() -> fail.onMapFailed(e.getMessage()));
    }

    private final Runnable draw = new Runnable() {
        @Override public void run() {
            if (!running || renderer == null || surface == null) return;
            long t0 = SystemClock.uptimeMillis();
            boolean moving;
            try {
                moving = render(t0);
                if (!surface.swap()) throw new IllegalStateException("swap");
            } catch (RuntimeException e) {
                broken(e);
                return;
            }
            long cost = SystemClock.uptimeMillis() - t0;
            // Berat terus-menerus (bukan sesekali): menyerah sebelum mengganggu tombol.
            slow = cost > 140 ? slow + 1 : Math.max(0, slow - 1);
            if (++frames > 20 && slow > 25) {
                broken(new IllegalStateException("terlalu berat, " + cost + " ms per gambar"));
                return;
            }
            Handler h = gl;
            if (h != null) h.postDelayed(this, Math.max(8, (moving ? step : 400) - cost));
        }
    };

    /** true bila gambarnya masih berubah; saat mobil berhenti cukup beberapa kali per detik. */
    private boolean render(long now) {
        State s = state;
        CityRenderer.Frame f = frame;
        f.night = s.night;
        f.gps = s.gps && s.mesh != null;
        f.flat = s.flat;
        f.time = now % 3_600_000L / 1000f;
        f.route = null;
        if (s.mesh != null && s.mesh != drawn) {
            renderer.setMesh(s.mesh);
            drawn = s.mesh;
        }
        boolean moving = true;
        if (f.gps) {
            CityMesh m = s.mesh;
            float ahead = s.speed * Math.min(1.6f, (now - s.at) / 1000f);
            double tx = s.x + s.dirX * ahead / m.scale, ty = s.y + s.dirZ * ahead / m.scale;
            double gap = Double.isNaN(carX) ? 1e9 : Math.hypot(tx - carX, ty - carY) * m.scale;
            float k = Math.min(1, step / 260f);
            if (gap > 90) {
                carX = tx;
                carY = ty;
            } else {
                carX += (tx - carX) * k;
                carY += (ty - carY) * k;
            }
            float dh = Float.isNaN(head) ? 0 : (float) Math.atan2(Math.sin(s.heading - head), Math.cos(s.heading - head));
            head = Float.isNaN(head) || gap > 90 ? s.heading : head + dh * k * 0.8f;
            if (Double.isNaN(baseX) || Math.hypot(m.cx - baseX, m.cy - baseY) * m.scale > 20_000) {
                baseX = m.cx;
                baseY = m.cy;
            }
            f.offX = (float) ((m.cx - baseX) * m.scale);
            f.offZ = (float) ((m.cy - baseY) * m.scale);
            f.x = (float) (carX - m.cx) * m.scale;
            f.z = (float) (carY - m.cy) * m.scale;
            f.heading = head;
            if (!s.flat) rise(m, f, now);
            float want = s.route != null ? Math.max(95, Math.min(230, s.turn * 2.2f + 60)) : 160;
            f.span += (want - f.span) * 0.08f;
            if (s.route != null) {
                f.route = fromCar(s.route, f.x, f.z);
                f.turn = Math.max(0, s.turn - Math.min(s.turn, ahead));
            }
            moving = s.speed > 0.5f || gap > 0.4 || Math.abs(dh) > 0.01f || Math.abs(want - f.span) > 1
                    || Math.abs(rise - f.rise) > 0.01f;
        }
        // Memakai ukuran permukaan yang sebenarnya, supaya gambarnya selalu memenuhi kartu.
        int w = surface.width(), h = surface.height();
        renderer.draw(f, w > 0 ? w : bufW, h > 0 ? h : bufH);
        CityRenderer.check("gambar");
        return moving;
    }

    /** Di jalan sempit kamera naik sampai mobilnya tidak tertutup gedung, lalu turun lagi setelah lega. */
    private void rise(CityMesh m, CityRenderer.Frame f, long now) {
        if (now - looked >= 250) {
            looked = now;
            float need = 0;
            while (need < 1 && covered(m, f, need)) need = Math.min(1, need + 0.2f);
            if (need >= rise) {
                rise = need;
                free = now;
            } else if (now - free > 2000) {
                rise = need;
            }
        }
        f.rise += (rise - f.rise) * 0.07f;
    }

    /** Diperiksa di posisi sekarang dan sedikit di depan, supaya kameranya naik sebelum tertutup. */
    private static boolean covered(CityMesh m, CityRenderer.Frame f, float rise) {
        float fx = (float) Math.sin(f.heading), fz = (float) -Math.cos(f.heading), sx = -fz, sz = fx;
        float back = CityRenderer.back(rise), off = CityRenderer.side(rise), y = CityRenderer.height(rise);
        for (int go = 0; go <= 12; go += 12) {
            float x = f.x + fx * go, z = f.z + fz * go, ex = x - fx * back - sx * off, ez = z - fz * back - sz * off;
            for (int side = -1; side <= 1; side++) {
                if (m.blocked(ex, y, ez, x + sx * 1.8f * side, 1.5f, z + sz * 1.8f * side)) return true;
            }
        }
        return false;
    }

    /** Jalur dimulai dari mobil: titik yang sudah dilewati dibuang. */
    static float[] fromCar(float[] r, float x, float z) {
        int best = 0;
        float d = Float.MAX_VALUE;
        int n = Math.min(r.length / 2 - 1, 12);
        for (int i = 0; i < n; i++) {
            float k = RoadGraph.distance(x, z, r[i * 2], r[i * 2 + 1], r[i * 2 + 2], r[i * 2 + 3]);
            if (k < d) {
                d = k;
                best = i;
            }
        }
        int rest = r.length - (best + 1) * 2;
        float[] o = new float[rest + 2];
        o[0] = x;
        o[1] = z;
        System.arraycopy(r, (best + 1) * 2, o, 2, rest);
        return o;
    }
}
