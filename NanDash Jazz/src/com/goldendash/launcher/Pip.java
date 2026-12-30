package com.goldendash.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.media.session.MediaController;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Video dari aplikasi lain yang menjadi jendela kecil (PIP) saat tombol Home ditekan. Android tidak memberi tahu
 * launcher bahwa ada jendela PIP dan tidak mengizinkannya memindahkan jendela itu. Jadi: adanya video disimpulkan
 * dari sesi media aplikasi video yang masih memutar, dan pemindahan ke kartu peta dicoba lewat ADB headunit bila
 * aktif. Tanpa ADB, jendelanya tetap di tempat yang dipilih Android dan bisa digeser dengan jari.
 */
final class Pip {
    private static final String[] VIDEO = {"com.google.android.youtube", "com.netflix.mediaclient", "com.vidio.android",
        "com.disney.disneyplus", "in.startv.hotstar", "com.amazon.avod.thirdpartyclient", "com.viki.android",
        "com.bilibili.app.in", "com.bstar.intl", "tv.twitch.android.app", "org.videolan.vlc", "com.mxtech.videoplayer.ad",
        "com.android.chrome", "org.mozilla.firefox", "com.sec.android.app.sbrowser", "com.brave.browser", "com.iqiyi.i18n",
        "com.tencent.qqlivei18n"};

    interface Result {
        /** pinned: 1 ada jendela PIP, 0 tidak ada, -1 tidak bisa dipastikan. moved: jendelanya sudah di kartu. */
        void onPip(int pinned, boolean moved);
    }

    private Pip() { }

    static boolean supported(Context c) {
        return Build.VERSION.SDK_INT >= 26 && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    /** Aplikasi video yang sedang memutar di belakang, atau null. */
    static String playing(Context c) {
        if (!supported(c)) return null;
        for (MediaController m : Media.get(c).sessions())
            if (Media.isPlaying(m) && video(c, m.getPackageName())) return m.getPackageName();
        return null;
    }

    private static boolean video(Context c, String pkg) {
        for (String v : VIDEO) if (v.equals(pkg)) return true;
        if (Build.VERSION.SDK_INT < 26) return false;
        try {
            return c.getPackageManager().getApplicationInfo(pkg, 0).category == ApplicationInfo.CATEGORY_VIDEO;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static final Pattern BLOCK = Pattern.compile("(?:Stack|RootTask) id=(\\d+)");
    private static final Pattern BOUNDS = Pattern.compile("bounds=\\[(-?\\d+),(-?\\d+)]\\[(-?\\d+),(-?\\d+)]");

    /** {id, kiri, atas, kanan, bawah} jendela PIP dari keluaran "am stack list"; null bila tidak ada. */
    static int[] find(String s) {
        Matcher m = BLOCK.matcher(s);
        int from = -1, id = 0;
        while (true) {
            boolean more = m.find();
            if (from >= 0) {
                String b = s.substring(from, more ? m.start() : s.length());
                if (b.contains("pinned")) {
                    Matcher r = BOUNDS.matcher(b);
                    int[] o = {id, 0, 0, 0, 0};
                    if (r.find()) for (int i = 1; i <= 4; i++) o[i] = Integer.parseInt(r.group(i));
                    return o;
                }
            }
            if (!more) return null;
            from = m.start();
            id = Integer.parseInt(m.group(1));
        }
    }

    private static String first(String s) {
        int n = s.indexOf('\n');
        return n < 0 ? s : s.substring(0, n);
    }

    /** Coba pindahkan jendela PIP ke {@code r} (piksel layar). */
    static void place(final Context c, final Rect r, final Result done) {
        final Handler h = new Handler(Looper.getMainLooper());
        if (!LocalAdb.debuggingOn(c)) {
            done.onPip(-1, false);
            return;
        }
        LocalAdb.run(c, "am stack list", null, (res, out) -> {
            final int[] w = res == LocalAdb.DONE ? find(out) : null;
            if (res != LocalAdb.DONE || !BLOCK.matcher(out).find()) {
                Trail.add(c, "video kecil: adb " + res);
                h.post(() -> done.onPip(-1, false));
            } else if (w == null) {
                h.post(() -> done.onPip(0, false));
            } else {
                // Dipisah spasi: bantuan "am" menulis koma, tetapi Android membaca empat angka terpisah.
                String b = r.left + " " + r.top + " " + r.right + " " + r.bottom;
                String cmd = (Build.VERSION.SDK_INT >= 31 ? "am task resize " : "am stack resize-animated ") + w[0] + " " + b
                        + "; sleep 1; am stack list";
                LocalAdb.run(c, cmd, null, (res2, out2) -> {
                    int[] n = res2 == LocalAdb.DONE ? find(out2) : null;
                    final boolean ok = n != null && Math.abs(n[1] - r.left) < 24 && Math.abs(n[2] - r.top) < 24;
                    Trail.add(c, "video kecil: jendela " + w[0] + (ok ? " pindah ke kartu" : " tidak pindah: " + first(out2)));
                    h.post(() -> done.onPip(1, ok));
                });
            }
        });
    }

    /** Tutup jendela PIP; aplikasinya tetap terbuka di belakang. Tanpa ADB jendelanya hanya bisa ditutup dengan jari. */
    static void close(final Context c) {
        if (!LocalAdb.debuggingOn(c)) return;
        LocalAdb.run(c, "am stack list", null, (res, out) -> {
            int[] w = res == LocalAdb.DONE ? find(out) : null;
            if (w != null) LocalAdb.run(c, "am stack remove " + w[0], null, (r, o) -> Trail.add(c, "video kecil: ditutup"));
        });
    }
}
