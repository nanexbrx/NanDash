package com.goldendash.launcher;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Catatan kejadian penting (bangun, intro, video kecil, peta gagal) di berkas, karena logcat headunit sudah tertimpa
 * saat laptop disambungkan. Tanpa lokasi dan tanpa judul lagu. Dibaca dengan:
 * adb shell cat /sdcard/Android/data/com.goldendash.jazz/files/nandash.log
 */
final class Trail {
    private static final long MAX = 64 * 1024;
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();

    private Trail() { }

    static void add(Context c, String s) {
        Log.i("GoldenDash", s);
        final Context app = c.getApplicationContext();
        final Date at = new Date();
        WRITER.execute(() -> {
            try {
                File dir = app.getExternalFilesDir(null);
                if (dir == null) return;
                File f = new File(dir, "nandash.log");
                if (f.length() > MAX) f.renameTo(new File(dir, "nandash-lama.log"));
                try (FileOutputStream o = new FileOutputStream(f, true)) {
                    o.write((new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(at) + " " + s + "\n").getBytes("UTF-8"));
                }
            } catch (Exception ignored) {
                // Catatan tidak boleh mengganggu launcher.
            }
        });
    }
}
