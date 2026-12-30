package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;

/**
 * Mendiamkan dering telepon Bluetooth di headunit NWD tanpa menolak teleponnya. Layar telepon firmware cuma punya
 * Answer dan Decline, dan mode senyap HP tidak dikirim lewat Bluetooth. Dua cara, dipilih terus selama masih berdering:
 * <ul>
 * <li>Ada musik: firmware membisukan jalur musik dan menyetel volumenya ke 0 saat telepon masuk. Keduanya dibalik, dan jalur telepon, tempat
 * deringnya, dikecilkan ke tingkat terendah (-24 dB; Android melarang aplikasi biasa membisukannya penuh).</li>
 * <li>Tidak ada musik: bisu sementara dari firmware, yang mematikan amplifier dan lepas sendiri.</li>
 * </ul>
 * NanDash tidak memutar deringnya sendiri: di luar telepon, firmware mematikan aplikasi musik begitu aplikasi lain bersuara.
 */
final class CallMute {
    private static final String STATE = "key_bt_state";
    private static final int INCOMING = 3, OUTGOING = 4, ACTIVE = 5;
    private static final String REQUEST = "com.nwd.ACTION_REQUEST_SHORT_MUTE", TIME = "extra_short_mute_time";
    /** Lama tiap bisu dan jarak pengulangannya, milidetik. Firmware menerima waktunya per 10 ms. */
    private static final int HOLD = 1500, AGAIN = 1000, TICK = 250;
    private static final int VOICE = AudioManager.STREAM_VOICE_CALL, MUSIC = AudioManager.STREAM_MUSIC;
    private static CallMute it;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hold = this::hold;
    private final AudioManager am;
    /** Versi firmware dari pengatur volume; yang biasa dikunci di headunit NWD. Null di perangkat lain. */
    private Method setVolume, setMute;
    private boolean ringing, muted, quiet;
    private long heldAt, musicAt;
    private FrameLayout button;
    private ImageView icon;
    private TextView label;

    private CallMute(Context c) {
        ctx = c;
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try {
            setVolume = AudioManager.class.getMethod("setNwdStreamVolume", int.class, int.class, int.class);
            setMute = AudioManager.class.getMethod("setNwdStreamMute", int.class, boolean.class);
        } catch (NoSuchMethodException e) {
            setVolume = setMute = null;
        }
    }

    /** Mulai memantau telepon masuk; aman dipanggil berkali-kali. */
    static void start(Context c) {
        if (it != null) return;
        it = new CallMute(c.getApplicationContext());
        it.ctx.getContentResolver().registerContentObserver(Settings.System.getUriFor(STATE), false, new ContentObserver(it.h) {
            @Override public void onChange(boolean self) {
                it.check();
            }
        });
        // NanDash sempat mati selagi dering dikecilkan: kembalikan suara telepon.
        if (!it.incoming() && it.prefs().getBoolean("callQuiet", false)) {
            it.quiet = true;
            it.loud();
        }
        it.check();
    }

    private SharedPreferences prefs() {
        return ctx.getSharedPreferences("ui", Context.MODE_PRIVATE);
    }

    static boolean always(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("callSilent", false);
    }

    static void setAlways(Context c, boolean on) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("callSilent", on).apply();
    }

    private int state() {
        return Settings.System.getInt(ctx.getContentResolver(), STATE, 0);
    }

    private boolean incoming() {
        return state() == INCOMING;
    }

    private void check() {
        boolean now = incoming();
        if (now == ringing) return;
        ringing = now;
        if (now) {
            show();
            mute(always(ctx));
        } else {
            mute(false);
            hide();
        }
    }

    private void mute(boolean on) {
        muted = on;
        h.removeCallbacks(hold);
        if (on) hold();
        else loud();
        if (button == null) return;
        icon.setImageResource(on ? R.drawable.ic_volume : R.drawable.ic_mute);
        label.setText(on ? "Unmute" : "Mute");
        button.setContentDescription(on ? "Unmute ringtone" : "Mute ringtone");
    }

    private void hold() {
        // Dibaca lagi tiap kali, supaya suara telepon yang sudah diangkat tidak pernah ikut dibisukan.
        if (!muted || !incoming()) return;
        long now = SystemClock.uptimeMillis();
        // Diperiksa sering: firmware menyetel ulang kedua jalurnya sesaat setelah telepon masuk.
        if (am.isMusicActive()) musicAt = now;
        // Jeda sesaat antar lagu tidak dianggap berhenti: bisu amplifier akan ikut mematikan lagunya.
        if (setMute != null && musicAt != 0 && now - musicAt < AGAIN) {
            if (!quiet) prefs().edit().putBoolean("callQuiet", quiet = true).apply();
            if (am.getStreamVolume(VOICE) > 1) call(setVolume, VOICE, 1, 0);
            if (am.isStreamMute(MUSIC)) call(setMute, MUSIC, false);
            // Tingkat penuh, sama dengan yang dipasang firmware seusai telepon; keras lagunya diatur amplifier.
            int full = am.getStreamMaxVolume(MUSIC);
            if (am.getStreamVolume(MUSIC) < full) call(setVolume, MUSIC, full, 0);
        } else if (now - heldAt >= AGAIN) {
            heldAt = now;
            ctx.sendBroadcast(new Intent(REQUEST).putExtra(TIME, HOLD / 10));
        }
        h.postDelayed(hold, TICK);
    }

    /** Suara telepon kembali penuh; musiknya diam lagi selama telepon belum selesai, seperti yang diatur firmware. */
    private void loud() {
        heldAt = musicAt = 0;
        if (!quiet) return;
        quiet = false;
        prefs().edit().remove("callQuiet").apply();
        call(setVolume, VOICE, am.getStreamMaxVolume(VOICE), 0);
        int s = state();
        if (s == INCOMING || s == OUTGOING || s == ACTIVE) {
            call(setVolume, MUSIC, 0, 0);
            call(setMute, MUSIC, true);
        }
    }

    private void call(Method m, Object... args) {
        if (m == null) return;
        try {
            m.invoke(am, args);
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
    }

    // --- Tombol di atas layar telepon ---

    private void show() {
        if (button != null || !Settings.canDrawOverlays(ctx)) return;
        FrameLayout b = new FrameLayout(ctx);
        b.setBackground(Ui.over(32));
        icon = Ui.add(b, Ui.icon(ctx, R.drawable.ic_mute, Ui.TEXT), 38, 18, 52, 52);
        label = Ui.add(b, Ui.text(ctx, 24, Ui.medium, Ui.TEXT), 0, 76, 128, 34);
        label.setGravity(Gravity.CENTER);
        b.setLayoutParams(new FrameLayout.LayoutParams(Ui.px(128), Ui.px(124)));
        Ui.pressable(b, 32);
        b.setOnClickListener(v -> mute(!muted));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(Ui.px(128), Ui.px(124),
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        lp.x = Ui.px(16);
        // Panel telepon NWD mengisi kanan bawah layar mulai y 414; tombolnya tepat di atasnya.
        lp.y = Ui.px(-28);
        try {
            ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).addView(b, lp);
            button = b;
        } catch (RuntimeException ignored) { }
    }

    private void hide() {
        if (button == null) return;
        try {
            ((WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE)).removeView(button);
        } catch (RuntimeException ignored) { }
        button = null;
    }
}
