package com.goldendash.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.HardwareRenderer;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Pembuka setelah mobil menyala: lampu depan menyala, mobil parkir miring di antara dua garis menjadi N, lalu kamera
 * masuk lewat kaca depan ke Home. Salinan dari pratinjau/intro-nandash/intro.js; ubah dan lihat dulu di sana.
 * Digambar di thread sendiri, karena Home sedang dibangun di thread utama pada saat yang sama. Butuh Android 10.
 */
final class Intro extends SurfaceView implements SurfaceHolder.Callback, Runnable {
    interface Events {
        void introShown();

        /** Ceritanya mulai; sebelum itu gelap, menunggu layar siap. */
        void introStarted();

        /** complete: sampai habis atau dilewati; begun: sempat mulai. */
        void introEnded(boolean complete, boolean begun);
    }

    static final int BLACK = 0xFF07070F;
    private static final int GROUND = 0xFF2B2A5A, WHITE = 0xFFFFFFFF, LILAC = 0xFFB3B6FF, NIGHT = 0xFF16162E, BRAKE = 0xFFFF8A95,
            LILAC_DIM = 0xFF3D3C78, WHITE_DIM = 0xFF6E6DA8;
    /** Piksel (di 1280×720) per satuan logo; kapan mulai keluar; lamanya, dan lamanya bila dilewati. */
    private static final float K = 7.33f, OUT = 3.05f, EXIT = 0.6f, EXIT_SKIPPED = 0.36f;
    /** Arah parkir, jari-jari belokan, jarak awal, dan letak kaca depan dari tengah mobil. */
    private static final float TURN = (float) Math.toRadians(-41.6), BEND = 70, FAR = 46, GLASS_Y = -6.4f;
    /** Tujuh huruf di nandash.png, dua kali ukuran layar: letak, lebar, dan langkah ke huruf berikutnya. */
    private static final float[][] CELL = {{0, 248, 99.68f}, {248, 202, 76.96f}, {450, 210, 80.78f}, {660, 248, 99.68f},
        {908, 202, 76.96f}, {1110, 180, 65.79f}, {1290, 210, 80.78f}};
    private static final float[] DELAY = {0.15f, 0.125f, 0.10f, 0.075f, 0.05f, 0.025f, 0};
    private static final float[] LINE_X = {-14.5f, 5.9f};

    private final Events events;
    private final boolean boot;
    /** Keras suaranya; 0 = tanpa suara. */
    private final float gain;
    private volatile boolean running, skipped, focused;
    private Thread thread;

    Intro(Context c, float gain, boolean boot, Events events) {
        super(c);
        this.gain = gain;
        this.boot = boot;
        this.events = events;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        letters = BitmapFactory.decodeResource(c.getResources(), R.drawable.nandash, o);
        for (float[] q : CELL) total += q[2];
        beam.setShader(new LinearGradient(0, -18, 0, -66, 0x57D6D8FF, 0x00D6D8FF, Shader.TileMode.CLAMP));
        halo.setStyle(Paint.Style.STROKE);
        halo.setStrokeJoin(Paint.Join.ROUND);
        halo.setColor(GROUND);
        punch.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setZOrderOnTop(true);
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        getHolder().addCallback(this);
        setContentDescription("Skip intro");
        setOnClickListener(v -> skip());
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        focused = hasWindowFocus();
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        focused = has;
    }

    /** Langsung menuju Home dari titik mana pun. */
    void skip() {
        skipped = true;
    }

    @Override public void surfaceCreated(SurfaceHolder h) {
        running = true;
        thread = new Thread(this, "intro");
        thread.start();
    }

    @Override public void surfaceChanged(SurfaceHolder h, int format, int w, int height) { }

    @Override public void surfaceDestroyed(SurfaceHolder h) {
        running = false;
        try {
            thread.join(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        Track audio = gain > 0 ? Track.open(getContext()) : null;
        if (audio != null) audio.volume(gain);
        // Perendernya milik sendiri, bukan lockHardwareCanvas: hanya dengan destroy() bisa dipastikan gambar terakhir sudah
        // selesai di GPU sebelum permukaannya dibuang. Tanpa itu aplikasi crash di headunit (EGL_BAD_ALLOC).
        HardwareRenderer renderer = new HardwareRenderer();
        RenderNode node = new RenderNode("intro");
        node.setPosition(0, 0, getWidth(), getHeight());
        renderer.setOpaque(false);
        renderer.setContentRoot(node);
        renderer.setSurface(getHolder().getSurface());
        long first = 0, last = 0, slowest = 0, ready = 0;
        int frames = 0, late = 0;
        // Detik cerita, dan selisih terjauh antara gambar dan suara.
        float t = 0, apart = 0, leftAt = -1, length = EXIT;
        boolean started = false, whole = false;
        try {
            while (running) {
                long now = SystemClock.uptimeMillis(), took = now - last;
                if (first == 0) {
                    first = now;
                } else if (!started) {
                    // Gelap sampai layar benar-benar di depan dan sanggup mengikuti, tapi tidak lama.
                    started = calm(now, took) || skipped || now - first > (boot ? 4000 : 1500) && focused;
                    if (started) {
                        ready = now - first;
                        post(events::introStarted);
                        if (audio != null && !skipped) audio.start();
                    } else if (now - first > (boot ? 8000 : 4000)) {
                        // Tertutup layar lain terus: langsung ke Home.
                        break;
                    }
                } else if (!focused && leftAt < 0 && !skipped) {
                    // Kamera mundur atau layar lain muncul di depannya.
                    break;
                } else {
                    slowest = Math.max(slowest, took);
                    if (took > 25) late++;
                    float heard = audio == null || leftAt >= 0 ? Float.NaN : audio.heard(took);
                    if (Float.isNaN(heard)) {
                        // Tanpa suara, gambar yang tersendat memperlambat cerita, tidak melompatinya.
                        t += Math.min(took, 60) / 1000f;
                    } else {
                        // Gambar mengikuti suara yang benar-benar keluar dari speaker, dan tidak pernah mundur.
                        float next = t + took / 1000f, off = heard - next;
                        t = Math.max(t, Math.min(t + 0.1f, Math.abs(off) > 0.08f ? heard : next + off * 0.15f));
                        if (t > 0.3f) apart = Math.max(apart, Math.abs(heard - t));
                    }
                }
                last = now;
                if (leftAt < 0 && (skipped || t >= OUT)) {
                    leftAt = Math.min(t, OUT);
                    t = leftAt;
                    if (skipped) length = EXIT_SKIPPED;
                }
                float e = leftAt < 0 ? 0 : seg(t, leftAt, leftAt + length);
                Canvas c = node.beginRecording();
                try {
                    c.drawColor(0, PorterDuff.Mode.CLEAR);
                    if (e < 1) draw(c, leftAt < 0 ? t : leftAt, e);
                } finally {
                    node.endRecording();
                }
                int result = renderer.createRenderRequest().syncAndDraw();
                if ((result & (HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND | HardwareRenderer.SYNC_CONTEXT_IS_STOPPED)) != 0) break;
                if ((result & HardwareRenderer.SYNC_FRAME_DROPPED) != 0) SystemClock.sleep(4);
                if (audio != null) audio.drawn = t;
                if (frames++ == 0) post(events::introShown);
                if (skipped && audio != null) audio.volume(gain * (1 - e));
                if (e >= 1) {
                    whole = true;
                    break;
                }
            }
        } catch (RuntimeException gone) {
            // Permukaannya hilang di tengah gambar; Home sudah ada di belakangnya.
            Log.w("GoldenDash", "intro berhenti", gone);
        } finally {
            // Menunggu gambar yang masih dikerjakan; surfaceDestroyed menunggu thread ini.
            renderer.destroy();
            node.discardDisplayList();
        }
        Log.i("GoldenDash", "intro: siap setelah " + ready + " ms, " + frames + " gambar, " + late + " terlambat, paling lama " + slowest + " ms"
                + (audio != null ? ", selisih suara " + Math.round(apart * 1000) + " ms, jeda suara " + audio.delayMs + " ms" : "")
                + (whole ? "" : ", terputus"));
        // Gema nada terakhir boleh terdengar di atas Home.
        if (audio != null && (!whole || skipped)) audio.close();
        boolean finished = whole, begun = started;
        post(() -> events.introEnded(finished, begun));
    }

    private long calmSince, askedAt;
    private volatile long answeredAt;
    private boolean covered;

    /** Layar ini di depan, animasi booting selesai, thread utama menjawab cepat, dan gambar tidak tersendat. */
    private boolean calm(long now, long took) {
        if (now - askedAt > 200) {
            if (askedAt > 0 && answeredAt < askedAt) calmSince = 0;
            askedAt = now;
            post(() -> answeredAt = SystemClock.uptimeMillis());
            if (boot) covered = bootAnimation();
        }
        if (took > 40 || !focused || covered || answeredAt == 0) calmSince = 0;
        else if (calmSince == 0) calmSince = now;
        return calmSince > 0 && now - calmSince > (boot ? 700 : 250);
    }

    private static boolean bootAnimation() {
        try {
            java.lang.Process p = new ProcessBuilder("getprop", "init.svc.bootanim").start();
            try (InputStream in = p.getInputStream()) {
                // "running" selama animasinya tampil, "stopped" sesudahnya.
                return in.read() == 'r';
            }
        } catch (IOException unknown) {
            return false;
        }
    }

    /** Suara sekaligus jam bagi gambarnya: ia tahu detik ke berapa yang sedang terdengar, selambat apa pun speaker mulai. */
    private static final class Track implements Runnable {
        private static final int RATE = 48000, BYTES = 4;
        /** Hening dulu selagi penguat suara mobil bangun; lalu seberapa jauh suara boleh mendahului gambar. */
        private static final float LEAD = 0.25f, AHEAD = 0.4f;
        private final byte[] data;
        private final AudioTrack track;
        private final AudioTimestamp stamp = new AudioTimestamp();
        /** Detik cerita di layar: suara menunggu bila gambarnya macet. */
        volatile float drawn;
        private volatile boolean closed;
        private volatile int written;
        private long startedAt, askedAt, silentMs;
        private boolean known;
        long delayMs = -1;

        private Track(byte[] data, AudioTrack track) {
            this.data = data;
            this.track = track;
        }

        static Track open(Context c) {
            try (InputStream in = c.getAssets().open("intro.pcm")) {
                ByteArrayOutputStream all = new ByteArrayOutputStream(1 << 20);
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
                AudioFormat f = new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
                return new Track(all.toByteArray(), new AudioTrack.Builder().setAudioFormat(f)
                        .setBufferSizeInBytes((int) (RATE * AHEAD) * BYTES)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build());
            } catch (IOException | RuntimeException silent) {
                return null;
            }
        }

        void start() {
            startedAt = SystemClock.uptimeMillis();
            new Thread(this, "suara intro").start();
        }

        @Override public void run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
            try {
                int lead = (int) (RATE * LEAD) * BYTES, at = 0, piece = RATE / 50 * BYTES;
                byte[] silence = new byte[lead];
                boolean playing = false;
                while (!closed && at < lead + data.length) {
                    if (playing && drawn < OUT && at / BYTES / (float) RATE - LEAD > drawn + AHEAD) {
                        Thread.sleep(8);
                        continue;
                    }
                    boolean quiet = at < lead;
                    int n = track.write(quiet ? silence : data, quiet ? at : at - lead,
                            Math.min(piece, quiet ? lead - at : lead + data.length - at),
                            playing ? AudioTrack.WRITE_BLOCKING : AudioTrack.WRITE_NON_BLOCKING);
                    if (n < 0) break;
                    at += n;
                    written = at / BYTES;
                    // Android 10 baru berbunyi setelah penampungnya penuh, jadi diisi penuh dulu.
                    if (!playing && n == 0) {
                        track.play();
                        playing = true;
                    }
                }
                if (!closed) {
                    track.stop();
                    Thread.sleep(900);
                }
            } catch (RuntimeException | InterruptedException gone) {
                // Gambarnya jalan terus tanpa suara.
            } finally {
                synchronized (this) {
                    closed = true;
                    track.release();
                }
            }
        }

        /** Detik cerita yang terdengar saat gambar berikutnya terlihat; bukan angka bila suaranya tidak bisa ditanya. */
        synchronized float heard(long took) {
            if (closed) return Float.NaN;
            long now = SystemClock.uptimeMillis();
            if (now - askedAt > 50) {
                askedAt = now;
                if (track.getTimestamp(stamp) && stamp.framePosition > 0) {
                    if (!known) delayMs = now - startedAt - stamp.framePosition * 1000 / RATE;
                    known = true;
                }
            }
            // Satu gambar butuh sekitar dua penyegaran layar untuk sampai ke mata.
            if (known) return Math.max(0, Math.min(written / (float) RATE,
                    stamp.framePosition / (float) RATE + (now - stamp.nanoTime / 1_000_000L) / 1000f) - LEAD + 0.03f);
            // Belum berbunyi: cerita menunggu. Kalau kelamaan, jalan tanpa suara, karena suara yang menyusul pasti meleset.
            silentMs += Math.min(took, 60);
            if (silentMs < 1500) return 0;
            close();
            return Float.NaN;
        }

        synchronized void volume(float v) {
            if (!closed) track.setVolume(v);
        }

        synchronized void close() {
            if (closed) return;
            closed = true;
            try {
                track.pause();
                track.flush();
            } catch (IllegalStateException idle) {
                // Belum sempat berbunyi.
            }
            // Belum dimulai berarti tidak ada thread yang akan melepasnya.
            if (startedAt == 0) track.release();
        }
    }

    // --- Waktu ---

    private static float c01(float x) {
        return Math.max(0, Math.min(1, x));
    }

    private static float seg(float t, float a, float b) {
        return c01((t - a) / (b - a));
    }

    private static float lerp(float a, float b, float x) {
        return a + (b - a) * x;
    }

    private static float out(float x) {
        return 1 - (float) Math.pow(1 - x, 3);
    }

    private static float inOut(float x) {
        return x < 0.5f ? 4 * x * x * x : 1 - (float) Math.pow(-2 * x + 2, 3) / 2;
    }

    private static float hump(float x) {
        return (float) Math.sin(Math.PI * c01(x));
    }

    private static float spring(float t, float w, float d) {
        return t <= 0 ? 0 : 1 - (float) (Math.exp(-d * t) * Math.cos(w * t));
    }

    private static float ring(float t, float w, float d) {
        return t <= 0 ? 0 : (float) (Math.exp(-d * t) * Math.sin(w * t));
    }

    private static int mix(int a, int b, float x) {
        int o = 0xFF;
        for (int s = 16; s >= 0; s -= 8) o = o << 8 | Math.round(lerp(a >> s & 255, b >> s & 255, x));
        return o;
    }

    // --- Gambar ---

    /** Mobil dari atas: titik tengah 0,0, moncong ke atas. Tiap baris: titik awal, lalu kurva (6 angka) atau garis (2 angka). */
    private static final Path BODY = path(new float[][] {{-3.4f, -19.6f}, {-1.4f, -20.5f, 1.4f, -20.5f, 3.4f, -19.6f},
        {5.2f, -18.8f, 5.9f, -17.2f, 5.9f, -15}, {5.9f, 15.6f}, {5.9f, 18.4f, 4.6f, 19.7f, 2.2f, 19.9f}, {-2.2f, 19.9f},
        {-4.6f, 19.7f, -5.9f, 18.4f, -5.9f, 15.6f}, {-5.9f, -15}, {-5.9f, -17.2f, -5.2f, -18.8f, -3.4f, -19.6f}});
    private static final Path GLASS = path(new float[][] {{-3.9f, -6.4f}, {-4, -8.1f, -3.4f, -9, -2, -9.3f},
        {-0.7f, -9.6f, 0.7f, -9.6f, 2, -9.3f}, {3.4f, -9, 4, -8.1f, 3.9f, -6.4f}, {3.3f, -3.4f}, {-3.3f, -3.4f}});
    private static final Path REAR = path(new float[][] {{-3.1f, 10}, {3.1f, 10}, {3.7f, 13.2f}, {3.7f, 14.3f, 3, 14.8f, 2, 14.8f},
        {-2, 14.8f}, {-3, 14.8f, -3.7f, 14.3f, -3.7f, 13.2f}});
    private static final Path[] LIGHT = {light(-1), light(1)};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), beam = new Paint(Paint.ANTI_ALIAS_FLAG),
            halo = new Paint(Paint.ANTI_ALIAS_FLAG), punch = new Paint(Paint.ANTI_ALIAS_FLAG),
            image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Bitmap letters;
    private final Rect from = new Rect();
    private final RectF box = new RectF();
    private float total;

    private static Path path(float[][] d) {
        Path p = new Path();
        for (int i = 0; i < d.length; i++) {
            float[] q = d[i];
            if (i == 0) p.moveTo(q[0], q[1]);
            else if (q.length == 2) p.lineTo(q[0], q[1]);
            else p.cubicTo(q[0], q[1], q[2], q[3], q[4], q[5]);
        }
        p.close();
        return p;
    }

    private static Path light(int q) {
        return path(new float[][] {{q * 3.4f, -18.6f}, {q * 4.8f, -18.2f}, {q * 19, -66}, {-q, -66}});
    }

    /** t: detik cerita; e: seberapa jauh keluar lewat kaca depan, 0..1. */
    void draw(Canvas c, float t, float e) {
        int all = c.save();
        // 1280×720 di tengah kanvas; latarnya mengisi seluruh kanvas.
        float fit = Math.min(c.getWidth() / 1280f, c.getHeight() / 720f);
        c.translate((c.getWidth() - 1280 * fit) / 2, (c.getHeight() - 720 * fit) / 2);
        c.scale(fit, fit);

        float lamp = t < 0.15f ? 0 : c01(spring(t - 0.15f, 30, 11)) * (1 - hump(seg(t, 0.24f, 0.31f)) * 0.7f);
        float world = inOut(seg(t, 0.20f, 0.72f));
        float u = seg(t, 0.72f, 1.66f);
        // Sisa jalan; mesin hidup, lalu mobil mengangguk saat berhenti.
        float left = FAR * (1 - u * u * (3 - 2 * u)) + 0.45f * hump(seg(t, 0.40f, 0.72f)) - 1.5f * ring(t - 1.66f, 15, 7);
        float shake = hump(seg(t, 0.36f, 0.74f)) * (float) Math.sin(t * 150) * 0.16f;
        float brake = seg(t, 1.26f, 1.36f) * (1 - seg(t, 1.84f, 2.02f));
        // Dua kedip seperti mobil dikunci, lalu lampu padam.
        float shine = lamp * (1 - hump(seg(t, 1.80f, 1.91f))) * (1 - hump(seg(t, 1.95f, 2.06f))) * (1 - seg(t, 2.10f, 2.34f));
        float slide = inOut(seg(t, 2.02f, 2.52f)), dim = c01(e * 2);

        float half = 14.9f * K, gap = 50, cx = lerp(640, 640 - (2 * half + gap + total) / 2 + half, slide), cy = 360;
        // Letak mobil di busur belokan, dari tempat parkirnya.
        float a = TURN + left / BEND, sin = (float) Math.sin(a), cos = (float) Math.cos(a);
        float mx = BEND * (cos - (float) Math.cos(TURN)) + shake, my = BEND * (sin - (float) Math.sin(TURN));
        float px = cx + (mx - GLASS_Y * sin) * K, py = cy + (my + GLASS_Y * cos) * K;
        // Kamera: dekat saat mobil masuk, mundur untuk nama, lalu ke kursi pengemudi.
        float z = lerp(1.45f, 1, slide), m = inOut(c01(e * 1.5f)), s = z * (float) Math.exp(Math.log(48) * Math.pow(e, 1.7));
        float ox = lerp(640 + (px - 640) * z, 640, m), oy = lerp(360 + (py - 360) * z, 360, m);

        c.drawColor(world < 1 ? BLACK : GROUND);
        if (world > 0 && world < 1) {
            fill.setColor(GROUND);
            c.drawCircle(ox, oy, world * 900, fill);
        }
        c.translate(ox, oy);
        c.rotate((float) Math.toDegrees(-a * m));
        c.scale(s, s);
        c.translate(-px, -py);

        if (shine > 0 && e < 0.35f) {
            int k = car(c, cx + mx * K, cy + my * K, a);
            beam.setAlpha(Math.round(255 * shine));
            for (Path l : LIGHT) c.drawPath(l, beam);
            c.restoreToCount(k);
        }
        if (e < 0.35f && t > 2.08f && letters != null) {
            // Nama keluar dari balik garis kanan; huruf terakhir memimpin.
            int k = c.save();
            c.clipRect(cx + half, -2000, cx + 9000, 4000);
            float x = cx + half + gap;
            for (int i = 0; i < CELL.length; i++) {
                float q = out(seg(t, 2.08f + DELAY[i], 2.50f + DELAY[i])), l = x - (1 - q) * (total + gap) - 10;
                from.set((int) CELL[i][0], 0, (int) (CELL[i][0] + CELL[i][1]), 260);
                box.set(l, 295, l + CELL[i][1] / 2, 425);
                c.drawBitmap(letters, from, box, image);
                x += CELL[i][2];
            }
            c.restoreToCount(k);
        }
        // Garis parkir dicat dari bawah ke atas; bersama mobil menjadi N. Meredup saat mendekat, supaya tidak menyilaukan.
        fill.setColor(mix(WHITE, WHITE_DIM, dim));
        for (int i = 0; i < 2; i++) {
            float h = 28 * inOut(seg(t, 0.52f + 0.14f * i, 0.90f + 0.14f * i)), q = 2 * K * Math.min(1, h / 4), x = cx + LINE_X[i] * K;
            if (h <= 0) continue;
            box.set(x, cy + (14 - h) * K, x + 8.6f * K, cy + 14 * K);
            c.drawRoundRect(box, q, q, fill);
        }
        car(c, cx + mx * K, cy + my * K, a);
        float ring = seg(t, 1.34f, 1.66f);
        if (ring > 0) {
            halo.setStrokeWidth(3.4f * ring);
            c.drawPath(BODY, halo);
        }
        fill.setColor(world < 1 ? mix(NIGHT, LILAC, world) : mix(LILAC, LILAC_DIM, dim));
        c.drawPath(BODY, fill);
        fill.setColor(mix(BLACK, GROUND, world));
        c.drawPath(REAR, fill);
        c.drawPath(GLASS, fill);
        for (int q = -1; q <= 1; q += 2) {
            dot(c, q * 3.9f, -18, 2.1f, 1.3f, WHITE, shine);
            dot(c, q * 3.9f, 18.2f, 2.3f, 1.1f, BRAKE, brake);
        }
        if (e > 0) {
            // Kaca depan membuka ke Home.
            punch.setAlpha(Math.round(255 * c01(e * 5)));
            c.drawPath(GLASS, punch);
        }
        c.restoreToCount(all);
    }

    private static int car(Canvas c, float x, float y, float a) {
        int k = c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(a));
        c.scale(K, K);
        return k;
    }

    private void dot(Canvas c, float x, float y, float w, float h, int color, float alpha) {
        if (alpha <= 0) return;
        fill.setColor(color);
        fill.setAlpha(Math.round(255 * alpha));
        box.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
        c.drawRoundRect(box, h / 2, h / 2, fill);
        fill.setAlpha(255);
    }
}
