package com.goldendash.launcher;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

/**
 * Pengaman launcher: layar tidak boleh terkunci oleh tampilan yang terlalu berat atau rusak. Tiap mulai dihitung
 * "belum sehat" sampai layar berjalan lancar beberapa detik. Dua kali gagal berturut-turut → mode ringan (tanpa peta
 * 3D, gerakan, dan kemiringan kartu). Gagal lagi di mode ringan → layar darurat berisi daftar aplikasi saja.
 */
@SuppressLint("ApplySharedPref")
final class Health {
    static final int FULL = 0, LITE = 1, BARE = 2;
    /** Hasil tes kelancaran 3D: belum dites, sedang dites (tetap begini = tesnya membuat aplikasi mati), selesai. */
    static final int GL_NEW = 0, GL_TESTING = 1, GL_DONE = 2;
    /** Batas waktu satu gambar (ms) untuk 3D ringan dan 3D tajam. */
    static final float GL_OK = 36, GL_FAST = 11;

    private static final int LIMIT = 4;
    private static final long HEALTHY_AFTER = 12_000, RECOVER_AFTER = 90_000, STUCK = 9_000;

    static int level = FULL;

    private static volatile long beat;
    private static volatile boolean watching;
    private static boolean started;

    private Health() { }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("health", Context.MODE_PRIVATE);
    }

    /** Dipanggil sekali per proses, sebelum tampilan dibuat. commit(), karena proses bisa mati sesaat kemudian. */
    static void start(final Context ctx) {
        if (started) return;
        started = true;
        final Context c = ctx.getApplicationContext();
        SharedPreferences p = prefs(c);
        renew(c, p);
        if (p.getBoolean("pipTry", false)) {
            // Terakhir kali mati persis saat menyiapkan video kecil.
            p.edit().putBoolean("pipTry", false).putInt("pipFails", p.getInt("pipFails", 0) + 1).commit();
            Trail.add(c, "mati saat menyiapkan video, kali ke-" + p.getInt("pipFails", 0));
        }
        int fails = p.getInt("starts", 0);
        level = levelFor(fails, p.getInt("level", FULL));
        p.edit().putInt("starts", fails >= LIMIT ? 1 : fails + 1).putInt("level", level).commit();
        if (p.getInt("gl", GL_NEW) == GL_TESTING) failGl(c);
        Trail.add(c, "mulai, mode " + level + ", gagal beruntun " + fails + ", 3D " + glMs(c) + " ms");

        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StackTraceElement[] st = e.getStackTrace();
                prefs(c).edit().putString("crash", e + (st.length > 0 ? " di " + st[0] : ""))
                        .putInt("starts", prefs(c).getInt("starts", 0) + 1).commit();
            } catch (RuntimeException ignored) { }
            if (old != null) old.uncaughtException(t, e);
            else Process.killProcess(Process.myPid());
        });
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> prefs(c).edit().putInt("starts", 0).apply(), HEALTHY_AFTER);
        // Mode ringan bukan hukuman seumur hidup: setelah lama berjalan baik, mulai berikutnya mencoba satu tingkat di atasnya.
        h.postDelayed(() -> {
            if (level != FULL) prefs(c).edit().putInt("level", level - 1).apply();
        }, RECOVER_AFTER);
        watch(c, h);
    }

    /** Versi baru mungkin sudah memperbaiki sebabnya: semua catatan kegagalan dihapus. */
    private static void renew(Context c, SharedPreferences p) {
        long v = 0;
        try {
            v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }
        if (v == p.getLong("installed", -1)) return;
        SharedPreferences.Editor e = p.edit().putLong("installed", v).putInt("starts", 0).putInt("level", FULL)
                .putInt("pipFails", 0).putBoolean("pipTry", false);
        if (p.getFloat("glMs", 0) > 9000) e.putInt("gl", GL_NEW);
        e.commit();
    }

    /** Dicatat sebelum dan sesudah menyiapkan video kecil, supaya crash di situ tidak berulang tiap kali Home dibuka. */
    static void pipTrying(Context c, boolean on) {
        prefs(c).edit().putBoolean("pipTry", on).commit();
    }

    static int pipFails(Context c) {
        return prefs(c).getInt("pipFails", 0);
    }

    /**
     * Kerusakan yang tercatat (exception, layar macet) bernilai dua, jadi dua kali saja sudah turun tingkat. Mulai yang
     * terputus tanpa catatan bernilai satu, karena bisa saja mesin mobil dimatikan sebentar setelah dinyalakan.
     */
    static int levelFor(int fails, int last) {
        return fails >= LIMIT ? Math.min(BARE, last + 1) : last;
    }

    /** Layar macet terlalu lama: catat lalu hentikan proses, Android membuka launcher lagi dari awal. */
    private static void watch(final Context c, final Handler h) {
        beat = SystemClock.uptimeMillis();
        final Runnable tick = new Runnable() {
            @Override public void run() {
                beat = SystemClock.uptimeMillis();
                h.postDelayed(this, 1500);
            }
        };
        h.post(tick);
        Thread t = new Thread(() -> {
            long seen = SystemClock.uptimeMillis();
            while (true) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    return;
                }
                long now = SystemClock.uptimeMillis();
                // Proses ini sendiri baru dibekukan sistem (headunit tidur): mulai hitung dari awal.
                if (now - seen > 4000) beat = now;
                seen = now;
                if (!watching || now - beat < STUCK) continue;
                SharedPreferences p = prefs(c);
                p.edit().putString("crash", "Layar macet lebih dari " + STUCK / 1000 + " detik")
                        .putInt("starts", p.getInt("starts", 0) + 1).commit();
                Process.killProcess(Process.myPid());
            }
        }, "health");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    static void visible(boolean on) {
        beat = SystemClock.uptimeMillis();
        watching = on;
    }

    static boolean lite() {
        return level != FULL;
    }

    /** Kembali ke tampilan penuh atas permintaan pengguna. */
    static void reset(Context c) {
        prefs(c).edit().putInt("starts", 0).putInt("level", FULL).putInt("gl", GL_NEW).commit();
        level = FULL;
    }

    static void glTesting(Context c) {
        prefs(c).edit().putInt("gl", GL_TESTING).commit();
    }

    static void glResult(Context c, float ms, String gpu) {
        prefs(c).edit().putInt("gl", GL_DONE).putFloat("glMs", ms).putString("gpu", gpu == null ? "" : gpu).commit();
    }

    static void failGl(Context c) {
        glResult(c, 9999, prefs(c).getString("gpu", ""));
    }

    static boolean glTested(Context c) {
        return prefs(c).getInt("gl", GL_NEW) == GL_DONE;
    }

    static float glMs(Context c) {
        return prefs(c).getFloat("glMs", 9999);
    }
}
