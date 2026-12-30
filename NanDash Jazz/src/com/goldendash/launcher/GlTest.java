package com.goldendash.launcher;

import android.content.Context;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.util.Arrays;

/**
 * Tes kelancaran 3D di luar layar: menggambar kota contoh seberat kota sungguhan dan mengukur waktunya sampai GPU
 * benar-benar selesai. Dicatat "sedang dites" dulu, jadi bila drivernya membuat aplikasi mati, 3D tidak dicoba lagi.
 */
final class GlTest {
    interface Done {
        void done(boolean ok, float ms, String gpu);
    }

    private static boolean running;

    private GlTest() { }

    static void run(final Context ctx, final Done done) {
        if (running) return;
        running = true;
        final Context c = ctx.getApplicationContext();
        Health.glTesting(c);
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
            float ms = 9999;
            String gpu = "";
            GlSurface s = null;
            try {
                int w = 444, h = 321;
                s = new GlSurface(null, w, h);
                gpu = GLES30.glGetString(GLES30.GL_RENDERER);
                CityRenderer r = new CityRenderer();
                r.init();
                r.setMesh(CityMesh.build(Arrays.asList(new CityMesh.Tile(0, 0, sample())), 0.5, 0.5, 2440));
                CityRenderer.Frame f = new CityRenderer.Frame();
                f.gps = true;
                f.night = true;
                float[] ts = new float[40];
                for (int i = 0; i < ts.length; i++) {
                    f.z = -i * 1.5f;
                    long t0 = System.nanoTime();
                    r.draw(f, w, h);
                    GLES30.glFinish();
                    ts[i] = (System.nanoTime() - t0) / 1e6f;
                    // GPU yang terlalu lambat: tidak perlu diteruskan.
                    if (i == 3 && ts[i] > 400) {
                        Arrays.fill(ts, ts[i]);
                        break;
                    }
                }
                CityRenderer.check("tes");
                Arrays.sort(ts);
                // Persentil 70: yang dirasakan mata adalah gambar yang lambat, bukan rata-ratanya.
                ms = ts[28];
            } catch (RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("GoldenDash", "tes GL", e);
            } finally {
                if (s != null) s.release();
            }
            Health.glResult(c, ms, gpu);
            final float fms = ms;
            final String fg = gpu;
            new Handler(Looper.getMainLooper()).post(() -> {
                running = false;
                done.done(fms <= Health.GL_OK, fms, fg);
            });
        }, "gl-test");
        t.start();
    }

    /** Kota kotak-kotak: jalan tiap ±60 m dan gedung di antaranya, kira-kira sepadat pusat Semarang. */
    static Mvt sample() {
        Mvt m = Mvt.read(new byte[0]);
        float cell = 0.0246f;
        for (int i = 10; i <= 30; i++) {
            for (int d = 0; d < 2; d++) {
                Mvt.Feature f = new Mvt.Feature();
                f.type = Mvt.LINE;
                f.cls = i % 4 == 0 ? "primary" : "minor";
                for (int j = 10; j < 30; j++) {
                    float a = i * cell + 0.008f, b = j * cell + 0.008f;
                    f.parts.add(d == 0 ? new float[] {a, b, a, b + cell} : new float[] {b, a, b + cell, a});
                }
                m.roads.add(f);
            }
        }
        for (int i = 10; i < 30; i++) {
            for (int j = 10; j < 30; j++) {
                for (int k = 0; k < 4; k++) {
                    Mvt.Feature f = new Mvt.Feature();
                    f.type = Mvt.POLYGON;
                    f.height = 4 + (i * 7 + j * 13 + k * 5) % 17;
                    float x = i * cell + 0.0125f + (k % 2) * 0.0095f, y = j * cell + 0.0125f + (k / 2) * 0.0095f, s = 0.0075f;
                    f.parts.add(new float[] {x, y, x + s, y, x + s, y + s, x, y + s, x, y});
                    m.buildings.add(f);
                }
            }
        }
        return m;
    }
}
