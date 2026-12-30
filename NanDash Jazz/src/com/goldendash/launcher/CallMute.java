package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * Mendiamkan dering telepon Bluetooth di headunit NWD tanpa menolak teleponnya. Layar telepon firmware cuma punya
 * Answer dan Decline, dan mode senyap HP tidak dikirim lewat Bluetooth. Yang dipakai bisu sementara dari firmware, diulang
 * selama telepon masih berdering: begitu diangkat, ditolak, atau NanDash mati, suaranya kembali sendiri.
 */
final class CallMute {
    private static final String STATE = "key_bt_state";
    private static final int INCOMING = 3;
    private static final String REQUEST = "com.nwd.ACTION_REQUEST_SHORT_MUTE", TIME = "extra_short_mute_time";
    /** Lama tiap bisu dan jarak pengulangannya, milidetik. Firmware menerima waktunya per 10 ms. */
    private static final int HOLD = 1500, AGAIN = 1000;
    private static CallMute it;

    private final Context ctx;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hold = this::hold;
    private boolean ringing, muted;
    private FrameLayout button;
    private ImageView icon;
    private TextView label;

    private CallMute(Context c) {
        ctx = c;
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
        it.check();
    }

    static boolean always(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("callSilent", false);
    }

    static void setAlways(Context c, boolean on) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("callSilent", on).apply();
    }

    private boolean incoming() {
        return Settings.System.getInt(ctx.getContentResolver(), STATE, 0) == INCOMING;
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
        if (button == null) return;
        icon.setImageResource(on ? R.drawable.ic_volume : R.drawable.ic_mute);
        label.setText(on ? "Unmute" : "Mute");
        button.setContentDescription(on ? "Unmute ringtone" : "Mute ringtone");
    }

    private void hold() {
        // Dibaca lagi tiap kali, supaya suara telepon yang sudah diangkat tidak pernah ikut dibisukan.
        if (!muted || !incoming()) return;
        ctx.sendBroadcast(new Intent(REQUEST).putExtra(TIME, HOLD / 10));
        h.postDelayed(hold, AGAIN);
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
