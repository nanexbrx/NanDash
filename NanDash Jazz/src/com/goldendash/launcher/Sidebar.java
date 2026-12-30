package com.goldendash.launcher;

import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Bar kaca melayang: status WiFi/Bluetooth, lalu Home, Cek Saldo, Musik, Aplikasi, dan Setelan. Diketuk, atau digeser
 * dengan jari lalu dilepas di tujuannya.
 */
final class Sidebar extends FrameLayout {
    interface Nav {
        void go(int screen);
    }

    static final int HOME = 0, APPS = 1, SETTINGS = 2;
    static final String[] MAPS = {"com.google.android.apps.maps", "com.waze"};
    static final String[] MUSIC = {"com.spotify.music", "com.google.android.apps.youtube.music",
        "com.tencent.ibg.joox", "com.apple.android.music"};
    private static final float RADIUS = 44, TOP = 66, STEP = 122, ITEM_H = 116;

    private final ImageView wifi, bt;
    private final View noWifi;
    private final Item home, apps, settings;
    private final Item[] items = new Item[5];
    private final Thumb thumb;
    private int at;
    private float downX, downY;
    private boolean dragging;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refresh();
        }
    };

    /** x, y: letaknya di layar, untuk latar yang terlihat lewat kacanya. */
    Sidebar(Context c, final Nav nav, float x, float y) {
        super(c);
        setBackground(new Glass(c, RADIUS, x, y));
        setElevation(Ui.px(10));
        thumb = Ui.add(this, new Thumb(c, true, Glass.thumb(RADIUS - 6)), 6, TOP, 92, ITEM_H);
        wifi = Ui.add(this, Ui.icon(c, R.drawable.ic_wifi, Ui.BAR_OFF), 19, 22, 30, 30);
        noWifi = Ui.add(this, new View(c), 32.5f, 20, 3, 34);
        noWifi.setBackground(Ui.round(Ui.BAR_OFF, 2));
        noWifi.setRotation(-45);
        bt = Ui.add(this, Ui.icon(c, R.drawable.ic_bluetooth, Ui.BAR_OFF), 57, 22, 30, 30);

        home = item(c, 0, R.drawable.ic_home, "Home", v -> nav.go(HOME));
        Item balance = item(c, 1, R.drawable.ic_card, "Card\nBalance", v -> Balance.open(getContext()));
        balance.setOnLongClickListener(v -> {
            Balance.pick(getContext());
            return true;
        });
        item(c, 2, R.drawable.ic_music, "Music", v -> {
            if (!Media.openPlayer(getContext()))
                Toast.makeText(getContext(), "No music player installed", Toast.LENGTH_SHORT).show();
        });
        apps = item(c, 3, R.drawable.ic_grid, "Apps", v -> nav.go(APPS));
        settings = item(c, 4, R.drawable.ic_gear, "Settings", v -> nav.go(SETTINGS));
        select(HOME);
    }

    private Item item(Context c, int i, int icon, String label, OnClickListener click) {
        Item it = items[i] = Ui.add(this, new Item(c, icon, label), 6, TOP + i * STEP, 92, ITEM_H);
        it.setOnClickListener(click);
        return it;
    }

    void select(int screen) {
        at = screen == APPS ? 3 : screen == SETTINGS ? 4 : 0;
        light(at);
        thumb.go(Ui.pxf(at * STEP));
    }

    private void light(int k) {
        for (int i = 0; i < items.length; i++) items[i].select(i == k);
    }

    View homeIcon() {
        return home.icon;
    }

    // --- Penanda kacanya bisa digeser ---

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
            dragging = false;
        } else if (a == MotionEvent.ACTION_MOVE && !dragging) {
            float dy = Math.abs(e.getY() - downY);
            // Hanya mulai dari tujuan yang aktif, supaya jari yang tergelincir saat menyetir tidak membuka apa pun.
            dragging = dy > Ui.px(16) && dy > Math.abs(e.getX() - downX) && Math.abs(spot(downY) - at) < 0.6f;
        }
        return dragging;
    }

    /** Tujuan (boleh pecahan) di bawah letak y. */
    private float spot(float y) {
        return (y - Ui.pxf(TOP + ITEM_H / 2)) / Ui.pxf(STEP);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!dragging) return false;
        int last = items.length - 1, k = Math.max(0, Math.min(last, Math.round(spot(e.getY()))));
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_MOVE) {
            thumb.hold(Ui.pxf(STEP) * Math.max(-0.06f, Math.min(last + 0.06f, spot(e.getY()))));
            light(k);
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            light(at);
            thumb.go(Ui.pxf(at * STEP));
            // Tujuan yang berupa layar memindahkan penandanya lagi lewat select(); yang membuka aplikasi tidak.
            if (a == MotionEvent.ACTION_UP && k != at) items[k].performClick();
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private void refresh() {
        Context c = getContext();
        ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
        boolean on = ni != null && ni.isConnected();
        wifi.setAlpha(on ? 1f : 0.55f);
        noWifi.setVisibility(on ? View.GONE : View.VISIBLE);
        boolean btOn = false;
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            btOn = ba != null && ba.isEnabled();
        } catch (RuntimeException ignored) { }
        bt.setAlpha(btOn ? 1f : 0.35f);
    }

    @SuppressWarnings("deprecation")
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter f = new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION);
        f.addAction(BluetoothAdapter.ACTION_STATE_CHANGED);
        getContext().registerReceiver(rx, f);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        getContext().unregisterReceiver(rx);
        super.onDetachedFromWindow();
    }

    private static final class Item extends FrameLayout {
        private final ImageView icon;
        private final TextView label;

        Item(Context c, int res, String text) {
            super(c);
            boolean two = text.indexOf('\n') > 0;
            icon = Ui.add(this, Ui.icon(c, res, Ui.BAR_OFF), two ? 24 : 21, two ? 7 : 17, two ? 44 : 50, two ? 44 : 50);
            label = Ui.add(this, Ui.text(c, 24, Ui.medium, Ui.BAR_OFF), 0, two ? 53 : 74, 92, two ? 60 : 32);
            label.setSingleLine(false);
            label.setMaxLines(two ? 2 : 1);
            label.setLetterSpacing(-0.04f);
            select(false);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setText(text);
            setContentDescription(text.replace('\n', ' '));
            Ui.pressable(this, RADIUS - 6);
        }

        void select(boolean on) {
            setSelected(on);
            icon.setImageTintList(ColorStateList.valueOf(on ? Ui.BAR_ON : Ui.BAR_OFF));
            label.setTextColor(on ? Ui.BAR_ON : Ui.BAR_OFF);
        }
    }

    /**
     * Aplikasi cek saldo kartu (NFC bawaan headunit). Namanya berbeda-beda per merek: dicari dari labelnya, dan bila
     * tidak ketemu pengguna memilih sekali. Tekan lama tombolnya untuk mengganti.
     */
    static final class Balance {
        private static final String[] WORDS = {"saldo", "e money", "emoney", "e-money", "brizzi", "flazz", "tapcash",
            "kartu tol", "etoll", "e toll", "nfc", "balance"};

        private Balance() { }

        private static SharedPreferences prefs(Context c) {
            return c.getSharedPreferences("ui", Context.MODE_PRIVATE);
        }

        static void open(Context c) {
            Apps apps = Apps.get(c);
            String key = prefs(c).getString("balance", null);
            Apps.App a = key == null ? null : apps.byKey(key);
            if (a == null) a = apps.findLabel(WORDS);
            if (a == null) pick(c);
            else apps.launch(c, a);
        }

        static void pick(final Context c) {
            AppPicker.show(c, "Choose the card balance app", false, a -> {
                if (a == null) return;
                prefs(c).edit().putString("balance", a.key()).apply();
                Apps.get(c).launch(c, a);
            });
        }
    }
}
