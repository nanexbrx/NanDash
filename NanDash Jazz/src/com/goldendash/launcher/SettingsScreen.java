package com.goldendash.launcher;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Layar Setelan: kategori di kiri, beberapa baris besar di kanan, dan contoh Home yang langsung mengikuti pilihannya. */
final class SettingsScreen extends FrameLayout {
    private static final String[] CATS = {"Display", "Home cards", "Startup", "Permissions", "Connect", "Device"};
    private static final int PERMISSIONS = 3;
    private static final float ROW = 96, PANE_W = 824, IN = 24;

    /** Tetap di kategori yang sama saat tampilan dibangun ulang, misalnya setelah ganti tema. */
    private static int cat;

    private final HomeActivity act;
    private final TextView[] nav = new TextView[CATS.length];
    private Thumb thumb;
    private final FrameLayout[] panes = new FrameLayout[CATS.length];
    private final HomeMini[] minis = new HomeMini[2];
    private final View missing;
    private final Segments theme, side, clock, map;
    private final Toggle speed, lyrics, intro, sound, connect, silent;
    private final TextView wifiInfo, wifiBtn, typeBtn, phoneInfo, phoneBtn, homeBtn, homeInfo, locBtn, notifBtn, brightBtn, callBtn, testBtn, testInfo;
    private boolean testing;

    SettingsScreen(HomeActivity a) {
        super(a);
        act = a;
        FrameLayout box = Ui.add(this, new FrameLayout(a), 128, 12, 1140, 696);
        box.setBackground(Ui.card());
        TextView title = Ui.add(box, Ui.text(a, 40, Ui.medium, Ui.TEXT), 40, 16, 240, 84);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setText("Settings");
        thumb = Ui.add(box, new Thumb(a, true, Ui.round(Ui.GROUP, 22)), 16, 112, 268, 84);
        for (int i = 0; i < CATS.length; i++) {
            final int k = i;
            TextView t = nav[i] = Ui.add(box, Ui.text(a, 26, Ui.medium, Ui.TEXT2), 16, 112 + i * 88, 268, 84);
            t.setPadding(Ui.px(24), 0, 0, 0);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setText(CATS[i]);
            Ui.pressable(t, 22);
            t.setOnClickListener(v -> open(k));
            panes[i] = Ui.add(box, new FrameLayout(a), 300, 16, PANE_W, 664);
        }
        missing = Ui.add(box, new View(a), 252, 112 + PERMISSIONS * 88 + 37, 10, 10);
        missing.setBackground(Ui.round(Ui.TEXT, -1));

        FrameLayout g = group(0, true, 3);
        theme = segments(g, 0, "Theme", 128, new String[] {"Light", "Dark", "Auto"},
                i -> act.changeTheme(i == 0 ? Ui.LIGHT : i == 1 ? Ui.DARK : Ui.AUTO));
        side = segments(g, 1, "Menu side", 128, new String[] {"Left", "Right"}, i -> act.changeSidebar(i == 1));
        clock = segments(g, 2, "Clock", 128, new String[] {"12-hour", "24-hour"}, i -> act.changeClock(i == 1));

        g = group(1, true, 3);
        map = segments(g, 0, "Map", 128, new String[] {"Auto", "3D", "Flat"}, i -> {
            Ui.setMapPref(a, i == 0 ? Ui.AUTO : i == 1 ? Ui.MAP_3D : Ui.MAP_FLAT);
            act.mapChanged();
            if (i == 1 && !Health.glTested(a)) test();
            refresh();
        });
        speed = toggle(g, 1, "Speedometer", null, on -> act.changeSpeed(on));
        lyrics = toggle(g, 2, "Lyrics", null, on -> {
            Ui.setShowLyrics(a, on);
            refresh();
        });

        g = group(2, false, 4);
        intro = toggle(g, 0, "Startup intro", "Plays when the car turns on", on -> {
            Ui.setIntro(a, on);
            refresh();
        });
        sound = toggle(g, 1, "Intro sound", null, on -> {
            Ui.setIntroSound(a, on);
            refresh();
        });
        label(g, 2, "Preview", null);
        style(button(g, 2, 176, v -> act.playIntro()), PLAIN, "Play intro");
        homeInfo = label(g, 3, "Default home screen", "");
        homeBtn = button(g, 3, 200, v -> {
            if (HomeSwitch.isDefault(act)) HomeSwitch.restore(act, this::refresh);
            else HomeSwitch.makeDefault(act, this::refresh);
        });

        g = group(PERMISSIONS, false, 4);
        label(g, 0, "Location", "Map, speed and weather");
        locBtn = button(g, 0, 160, v -> act.askLocation());
        label(g, 1, "Notification access", "Song info and turn-by-turn directions");
        notifBtn = button(g, 1, 160, v -> Ui.start(act, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        label(g, 2, "Brightness control", "Brightness slider and car Wi-Fi");
        brightBtn = button(g, 2, 160, v -> Ui.start(act,
                new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + act.getPackageName()))));
        label(g, 3, "Mute button for calls", "Shows over the screen while the phone rings");
        callBtn = button(g, 3, 160, v -> Ui.start(act,
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + act.getPackageName()))));

        g = group(4, false, 4);
        connect = toggle(g, 0, "NanDash Connect", "Phones you pair can control this screen", on -> {
            Connect.get(a).enable(on);
            refresh();
        });
        wifiInfo = label(g, 1, "Car Wi-Fi", "");
        wifiBtn = button(g, 1, 160, v -> Hotspot.edit(act, this::refresh));
        label(g, 2, "Typing from the phone", "Fills the text field you tapped, never passwords");
        typeBtn = button(g, 2, 160, v -> Ui.start(act, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        phoneInfo = label(g, 3, "Paired phones", "");
        phoneBtn = button(g, 3, 176, v -> new AlertDialog.Builder(act, Ui.DIALOG).setTitle("Remove all paired phones?")
                .setMessage("Each phone has to scan the code again.")
                .setPositiveButton("Remove", (d, w) -> {
                    Connect.get(act).forget();
                    postDelayed(this::refresh, 300);
                }).setNegativeButton("Cancel", null).show());

        g = group(5, false, 4);
        testInfo = label(g, 0, "3D map test", "");
        testBtn = button(g, 0, 176, v -> test());
        label(g, 1, "Android settings", "Wi-Fi, Bluetooth and sound");
        style(button(g, 1, 176, v -> Ui.start(act, new Intent(Settings.ACTION_SETTINGS))), PLAIN, "Open");
        silent = toggle(g, 2, "Silent calls", "The car does not ring, calls still show on screen", on -> {
            CallMute.setAlways(a, on);
            refresh();
        });
        label(g, 3, "Version", null);
        TextView ver = Ui.add(g, Ui.text(a, 24, Ui.medium, Ui.TEXT2), PANE_W - IN - 360, 3 * ROW, 360, ROW);
        ver.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        ver.setText(act.version());

        open(cat);
        refresh();
    }

    private void open(int i) {
        boolean change = cat != i;
        cat = i;
        thumb.go(Ui.pxf(i * 88));
        for (int k = 0; k < CATS.length; k++) {
            boolean on = k == i;
            nav[k].setTextColor(on ? Ui.TEXT : Ui.TEXT2);
            nav[k].setSelected(on);
            panes[k].setVisibility(on ? VISIBLE : GONE);
        }
        if (change) for (int k = 0; k < panes[i].getChildCount(); k++) Motion.stagger(panes[i].getChildAt(k), k * 2);
    }

    // --- Bagian halaman ---

    private FrameLayout group(int pane, boolean mini, int rows) {
        float y = 0;
        if (mini) {
            FrameLayout f = Ui.add(panes[pane], new FrameLayout(act), 0, 0, PANE_W, 360);
            f.setBackground(Ui.round(Ui.GROOVE, 24));
            minis[pane] = Ui.add(f, new HomeMini(act), 124, 18, 576, 324);
            y = 376;
        }
        FrameLayout g = Ui.add(panes[pane], new FrameLayout(act), 0, y, PANE_W, rows * ROW);
        g.setBackground(Ui.round(Ui.GROUP, 24));
        for (int i = 1; i < rows; i++) Ui.add(g, new View(act), IN, i * ROW, PANE_W - 2 * IN, 1).setBackgroundColor(Ui.LINE);
        return g;
    }

    /** Nama setelan dan keterangannya; mengembalikan keterangan, null bila tidak ada. */
    private TextView label(FrameLayout g, int row, String s, String info) {
        TextView t = Ui.add(g, Ui.text(act, 26, Ui.medium, Ui.TEXT), IN, row * ROW + (info == null ? 0 : 16), 420, info == null ? ROW : 34);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setText(s);
        if (info == null) return null;
        TextView i = Ui.add(g, Ui.text(act, 20, Ui.regular, Ui.TEXT2), IN, row * ROW + 52, 540, 28);
        i.setText(info);
        return i;
    }

    private Segments segments(FrameLayout g, int row, String name, float w, String[] labels, Segments.Pick p) {
        label(g, row, name, null);
        float all = Segments.width(w, labels.length);
        return Ui.add(g, new Segments(act, w, labels, p), PANE_W - 12 - all, row * ROW + 6, all, Segments.H);
    }

    private interface OnToggle {
        void set(boolean on);
    }

    /** Seluruh barisnya bisa diketuk, supaya mudah kena. */
    private Toggle toggle(FrameLayout g, int row, String name, String info, OnToggle l) {
        label(g, row, name, info);
        Toggle t = Ui.add(g, new Toggle(act), 0, row * ROW, PANE_W, ROW);
        t.setContentDescription(name);
        t.setOnClickListener(v -> l.set(!t.on));
        return t;
    }

    private TextView button(FrameLayout g, int row, float w, OnClickListener click) {
        TextView b = Ui.add(g, Ui.text(act, 24, Ui.medium, Ui.TEXT), PANE_W - 12 - w, row * ROW + 10, w, 76);
        b.setGravity(Gravity.CENTER);
        Ui.pressable(b, 18);
        b.setOnClickListener(click);
        return b;
    }

    /** Perak = perlu dilakukan; biasa = boleh; polos = sudah beres, cuma keterangan. */
    private static final int NEEDED = 0, PLAIN = 1, DONE = 2;

    private static void style(TextView b, int kind, String s) {
        b.setText(s);
        b.setBackground(kind == NEEDED ? Ui.picked(18) : kind == PLAIN ? Ui.field(18) : null);
        b.setTextColor(kind == NEEDED ? Ui.ON_ACCENT : kind == PLAIN ? Ui.TEXT : Ui.TEXT2);
    }

    private static void permission(TextView b, boolean ok) {
        style(b, ok ? DONE : NEEDED, ok ? "Allowed" : "Allow");
    }

    /** Sakelar nyala/mati di ujung kanan baris. */
    private static final class Toggle extends FrameLayout {
        private final View track, knob;
        boolean on;

        Toggle(Context c) {
            super(c);
            track = Ui.add(this, new View(c), PANE_W - IN - 92, 22, 92, 52);
            knob = Ui.add(this, new View(c), PANE_W - IN - 87, 27, 42, 42);
            knob.setBackground(Ui.round(0xFFF4F5F6, -1));
            Ui.pressable(this, 24);
        }

        void set(boolean v, boolean enabled) {
            on = v;
            track.setBackground(Ui.round(v ? (Ui.dark ? 0xFF8A8F97 : 0xFF4A4E55) : Ui.dark ? 0x33FFFFFF : 0x40000000, 26));
            knob.animate().cancel();
            if (isShown()) knob.animate().translationX(Ui.px(v ? 40 : 0)).setDuration(160).start();
            else knob.setTranslationX(Ui.px(v ? 40 : 0));
            setSelected(v);
            setEnabled(enabled);
            track.setAlpha(enabled ? 1f : 0.4f);
            knob.setAlpha(enabled ? 1f : 0.4f);
        }
    }

    /** Tes kelancaran 3D; sekaligus jalan keluar dari mode ringan. */
    private void test() {
        if (testing) return;
        testing = true;
        testBtn.setText("Testing");
        testInfo.setText("Takes a few seconds");
        final boolean wasLite = Health.lite();
        if (wasLite) Health.reset(act);
        GlTest.run(act, (ok, ms, gpu) -> {
            testing = false;
            act.mapTested();
            if (wasLite) act.rebuild();
            else refresh();
            Toast.makeText(act, ok ? "The 3D map runs well on this head unit" : "The 3D map is too heavy, using the flat map", Toast.LENGTH_LONG).show();
        });
    }

    void refresh() {
        String t = Ui.themePref(act), m = Ui.mapPref(act);
        theme.choose(Ui.LIGHT.equals(t) ? 0 : Ui.DARK.equals(t) ? 1 : 2);
        side.choose(Ui.sidebarRight(act) ? 1 : 0);
        clock.choose(Ui.clock24(act) ? 1 : 0);
        map.choose(Ui.MAP_3D.equals(m) ? 1 : Ui.MAP_FLAT.equals(m) ? 2 : 0);
        speed.set(Ui.showSpeed(act), true);
        lyrics.set(Ui.showLyrics(act), true);
        intro.set(Ui.intro(act), true);
        sound.set(Ui.introSound(act), Ui.intro(act));
        for (HomeMini v : minis) v.invalidate();

        boolean home = HomeSwitch.isDefault(act), loc = Loc.allowed(act), notif = Media.allowed(act),
                bright = Settings.System.canWrite(act);
        style(homeBtn, home ? PLAIN : NEEDED, home ? "Switch back" : "Set NanDash");
        homeInfo.setText(home ? "NanDash opens first" : "Another home screen opens first now");
        permission(locBtn, loc);
        permission(notifBtn, notif);
        permission(brightBtn, bright);
        permission(callBtn, Settings.canDrawOverlays(act));
        silent.set(CallMute.always(act), true);
        missing.setVisibility(loc && notif && bright ? GONE : VISIBLE);
        boolean con = Connect.get(act).enabled();
        connect.set(con, true);
        wifiInfo.setText(Hotspot.known(act) ? Hotspot.name(act) : "Needed for the Wi-Fi code on the music card");
        style(wifiBtn, PLAIN, Hotspot.known(act) ? "Change" : "Set up");
        style(typeBtn, TypeService.on() ? DONE : PLAIN, TypeService.on() ? "Allowed" : "Allow");
        int phones = Connect.get(act).phones();
        phoneInfo.setText(phones == 0 ? "None yet" : phones == 1 ? "1 phone" : phones + " phones");
        style(phoneBtn, PLAIN, "Remove all");
        phoneBtn.setVisibility(phones == 0 ? GONE : VISIBLE);
        if (testing) return;
        boolean done = Health.glTested(act);
        style(testBtn, PLAIN, done ? "Test again" : "Start");
        float ms = Health.glMs(act);
        String gpu = Health.prefs(act).getString("gpu", "");
        testInfo.setText(Health.lite() ? "Light mode is on, the test turns it off" : !done ? "Checks how smoothly the 3D map runs"
                : ms > 9000 ? "3D is not supported" : Math.round(ms) + " ms per frame" + (gpu.isEmpty() ? "" : " on " + gpu));
    }
}
