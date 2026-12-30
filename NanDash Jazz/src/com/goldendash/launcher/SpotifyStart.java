package com.goldendash.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.widget.Toast;

import java.util.List;

/**
 * Tombol putar saat belum ada musik (headunit baru menyala): lanjutkan Spotify tanpa pindah layar. Pertama lewat
 * tombol media yang dikirim langsung ke Spotify. Spotify yang benar-benar mati bisa mengabaikannya; kalau begitu
 * Spotify dibuka sebentar, disuruh memutar, lalu layar kembali ke Home. Aplikasi lain tidak pernah dibuka.
 */
final class SpotifyStart {
    static final String PKG = "com.spotify.music";
    private static final long QUIET = 4500, OPEN = 15_000;

    interface Listener {
        void onStarting(boolean busy);
    }

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static boolean busy;

    private SpotifyStart() { }

    static boolean busy() {
        return busy;
    }

    static void play(final Activity a, final Listener l) {
        if (busy) return;
        if (Apps.get(a).find(PKG) == null) {
            Toast.makeText(a, "Spotify is not installed", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        l.onStarting(true);
        MediaController m = Media.get(a).session(PKG);
        if (m != null) m.getTransportControls().play();
        else button(a);
        wait(a, l, SystemClock.uptimeMillis(), false, 0);
    }

    /** opened: Spotify sudah dibuka di layar, jadi harus kembali ke Home setelah lagunya jalan. */
    private static void wait(final Activity a, final Listener l, final long since, final boolean opened, final int tries) {
        H.postDelayed(() -> {
            MediaController m = Media.get(a).session(PKG);
            long t = SystemClock.uptimeMillis() - since;
            if (m != null && Media.isPlaying(m)) {
                done(a, l, opened);
                return;
            }
            // Sesi baru muncul beberapa saat setelah prosesnya jalan; perintah putar diulang tiap ±1,5 detik.
            if (m != null && tries % 3 == 2) m.getTransportControls().play();
            if (t < (opened ? OPEN : QUIET)) {
                wait(a, l, since, opened, tries + 1);
            } else if (!opened && !a.isFinishing() && !a.isDestroyed()) {
                Apps.App s = Apps.get(a).find(PKG);
                if (s != null && Apps.get(a).launch(a, s)) wait(a, l, SystemClock.uptimeMillis(), true, 0);
                else done(a, l, false);
            } else {
                // Spotify tetap di layar supaya pengguna bisa melihat sebabnya (belum masuk akun, dsb.).
                done(a, l, false);
            }
        }, 500);
    }

    private static void done(Activity a, Listener l, boolean goHome) {
        busy = false;
        l.onStarting(false);
        if (!goHome) return;
        a.startActivity(new Intent(a, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        // Android 10+ bisa menahan perpindahan layar dari latar; tombol Home lewat ADB headunit tidak ditahan.
        if (LocalAdb.debuggingOn(a)) {
            H.postDelayed(() -> {
                if (!HomeActivity.shown()) LocalAdb.run(a, "input keyevent KEYCODE_HOME", null, (r, out) -> { });
            }, 1200);
        }
    }

    private static void button(Context c) {
        Intent q = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(PKG);
        List<ResolveInfo> rs = c.getPackageManager().queryBroadcastReceivers(q, 0);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[] {KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP}) {
            Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(PKG)
                    .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES | Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(now, now, action, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
            if (!rs.isEmpty() && rs.get(0).activityInfo != null)
                i.setComponent(new ComponentName(PKG, rs.get(0).activityInfo.name));
            try {
                c.sendBroadcast(i);
            } catch (RuntimeException ignored) { }
        }
    }
}
