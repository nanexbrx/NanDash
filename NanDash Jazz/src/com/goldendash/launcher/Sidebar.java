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
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** Bilah menu hitam piano: status WiFi/Bluetooth, lalu Home, Cek Saldo, Musik, Aplikasi, dan Setelan. */
final class Sidebar extends FrameLayout {
    interface Nav {
        void go(int screen);
    }

    static final int HOME = 0, APPS = 1, SETTINGS = 2;
    static final String[] MAPS = {"com.google.android.apps.maps", "com.waze"};
    static final String[] MUSIC = {"com.spotify.music", "com.google.android.apps.youtube.music",
        "com.tencent.ibg.joox", "com.apple.android.music"};
    private static final int FG = 0xFFFFFFFF, FG2 = 0xFFC9CCD1;

    private final ImageView wifi, bt;
    private final View noWifi;
    private final Item home, apps, settings;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            refresh();
        }
    };

    Sidebar(Context c, final Nav nav) {
        super(c);
        setBackground(new Panel(32, 0xFF303136, 0xFF0F1012, Ui.DOCK_RIM));
        wifi = Ui.add(this, Ui.icon(c, R.drawable.ic_wifi, FG), 19, 22, 30, 30);
        noWifi = Ui.add(this, new View(c), 32.5f, 20, 3, 34);
        noWifi.setBackground(Ui.round(FG, 2));
        noWifi.setRotation(-45);
        bt = Ui.add(this, Ui.icon(c, R.drawable.ic_bluetooth, FG), 57, 22, 30, 30);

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
        Item it = Ui.add(this, new Item(c, icon, label), 6, 68 + i * 125, 92, 118);
        it.setOnClickListener(click);
        return it;
    }

    void select(int screen) {
        home.select(screen == HOME);
        apps.select(screen == APPS);
        settings.select(screen == SETTINGS);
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
            icon = Ui.add(this, Ui.icon(c, res, FG2), two ? 24 : 21, two ? 7 : 17, two ? 44 : 50, two ? 44 : 50);
            label = Ui.add(this, Ui.text(c, 24, Ui.medium, FG2), 0, two ? 53 : 74, 92, two ? 60 : 32);
            label.setSingleLine(false);
            label.setMaxLines(two ? 2 : 1);
            label.setLetterSpacing(-0.04f);
            label.setGravity(Gravity.CENTER_HORIZONTAL);
            label.setText(text);
            setContentDescription(text.replace('\n', ' '));
            Ui.pressable(this, 24);
        }

        void select(boolean on) {
            setBackground(on ? new Panel(24, 0x3DFFFFFF, 0x1CFFFFFF, null) : null);
            setSelected(on);
            icon.setImageTintList(ColorStateList.valueOf(on ? FG : FG2));
            label.setTextColor(on ? FG : FG2);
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
