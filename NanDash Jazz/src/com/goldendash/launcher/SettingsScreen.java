package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Layar Setelan: pilihan tampilan di kiri; izin, tes perangkat, dan setelan Android di kanan. */
final class SettingsScreen extends FrameLayout {
    private static final float ROW = 86, TOP = 82, BTN_H = 76;

    private interface Pick {
        void pick(int i);
    }

    private final HomeActivity act;
    private final TextView[] theme, map, side, speed, lyrics, clock, intro;
    private final TextView launcherBtn, locBtn, notifBtn, brightBtn, testBtn, testInfo;
    private boolean testing;

    SettingsScreen(HomeActivity a) {
        super(a);
        act = a;
        FrameLayout box = Ui.add(this, new FrameLayout(a), 128, 12, 1140, 696);
        box.setBackground(Ui.card());
        TextView title = Ui.add(box, Ui.text(a, 40, Ui.bold, Ui.TEXT), 28, 18, 400, 54);
        title.setText("Settings");
        TextView ver = Ui.add(box, Ui.text(a, 18, Ui.regular, Ui.TEXT2), 728, 34, 384, 26);
        ver.setGravity(Gravity.END);
        ver.setText(act.version());

        theme = choices(box, 0, "Theme", new String[] {"Light", "Dark", "Auto"},
                i -> act.changeTheme(i == 0 ? Ui.LIGHT : i == 1 ? Ui.DARK : Ui.AUTO));
        map = choices(box, 1, "Map", new String[] {"Auto", "3D", "Flat"}, i -> {
            Ui.setMapPref(a, i == 0 ? Ui.AUTO : i == 1 ? Ui.MAP_3D : Ui.MAP_FLAT);
            act.mapChanged();
            if (i == 1 && !Health.glTested(a)) test();
            refresh();
        });
        side = choices(box, 2, "Menu side", new String[] {"Left", "Right"}, i -> act.changeSidebar(i == 1));
        speed = choices(box, 3, "Speedometer", new String[] {"Show", "Hide"}, i -> act.changeSpeed(i == 0));
        lyrics = choices(box, 4, "Lyrics", new String[] {"Show", "Hide"}, i -> {
            Ui.setShowLyrics(a, i == 0);
            refresh();
        });
        clock = choices(box, 5, "Clock", new String[] {"12-hour", "24-hour"}, i -> act.changeClock(i == 1));
        intro = choices(box, 6, "Startup intro", new String[] {"On", "Silent", "Off"}, i -> {
            Ui.setIntro(a, i < 2);
            if (i < 2) Ui.setIntroSound(a, i == 0);
            refresh();
        });

        launcherBtn = action(box, 0, "Home screen", v -> {
            if (HomeSwitch.isDefault(act)) HomeSwitch.restore(act, this::refresh);
            else HomeSwitch.makeDefault(act, this::refresh);
        });
        locBtn = action(box, 1, "Location (GPS)", v -> act.askLocation());
        notifBtn = action(box, 2, "Notification access", v -> Ui.start(act, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        brightBtn = action(box, 3, "Brightness control", v -> Ui.start(act,
                new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + act.getPackageName()))));
        testBtn = action(box, 4, "Device test", v -> test());
        testInfo = Ui.add(box, Ui.text(a, 18, Ui.regular, Ui.TEXT2), 628, TOP + 4 * ROW + 60, 290, 26);
        TextView sys = action(box, 5, "Android settings", v -> Ui.start(act, new Intent(Settings.ACTION_SETTINGS)));
        state(sys, false, "", "Open");
        TextView play = action(box, 6, "Intro preview", v -> act.playIntro());
        state(play, false, "", "Play");
        refresh();
    }

    private TextView label(FrameLayout box, float x, int row, String s) {
        TextView t = Ui.add(box, Ui.text(act, 27, Ui.medium, Ui.TEXT), x, TOP + row * ROW, 290, ROW);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setText(s);
        return t;
    }

    private TextView button(FrameLayout box, float x, int row, float w, OnClickListener click) {
        TextView b = Ui.add(box, Ui.text(act, 24, Ui.medium, Ui.TEXT), x, TOP + row * ROW + 5, w, BTN_H);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(-0.02f);
        Ui.pressable(b, 22);
        b.setOnClickListener(click);
        return b;
    }

    private TextView[] choices(FrameLayout box, int row, String name, String[] labels, final Pick p) {
        label(box, 28, row, name);
        int n = labels.length;
        float w = n > 2 ? 122 : 150, x = 594 - n * w - (n - 1) * 8;
        TextView[] out = new TextView[n];
        for (int i = 0; i < n; i++) {
            final int k = i;
            out[i] = button(box, x + i * (w + 8), row, w, v -> p.pick(k));
            out[i].setText(labels[i]);
        }
        return out;
    }

    private TextView action(FrameLayout box, int row, String name, OnClickListener click) {
        label(box, 628, row, name);
        return button(box, 922, row, 194, click);
    }

    private static void state(TextView b, boolean ok, String on, String off) {
        b.setText(ok ? on : off);
        paint(b, ok);
    }

    private static void paint(TextView b, boolean on) {
        b.setBackground(on ? Ui.accent(22) : Ui.field(22));
        b.setTextColor(on ? Ui.ON_ACCENT : Ui.TEXT);
        b.setSelected(on);
    }

    private static void choose(TextView[] b, int on) {
        for (int i = 0; i < b.length; i++) paint(b[i], i == on);
    }

    /** Tes kelancaran 3D; sekaligus jalan keluar dari mode ringan. */
    private void test() {
        if (testing) return;
        testing = true;
        testBtn.setText("Testing");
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
        choose(theme, Ui.LIGHT.equals(t) ? 0 : Ui.DARK.equals(t) ? 1 : 2);
        choose(map, Ui.MAP_3D.equals(m) ? 1 : Ui.MAP_FLAT.equals(m) ? 2 : 0);
        choose(side, Ui.sidebarRight(act) ? 1 : 0);
        choose(speed, Ui.showSpeed(act) ? 0 : 1);
        choose(lyrics, Ui.showLyrics(act) ? 0 : 1);
        choose(clock, Ui.clock24(act) ? 1 : 0);
        choose(intro, !Ui.intro(act) ? 2 : Ui.introSound(act) ? 0 : 1);
        state(launcherBtn, HomeSwitch.isDefault(act), "Active", "Set");
        state(locBtn, Loc.allowed(act), "Allowed", "Allow");
        state(notifBtn, Media.allowed(act), "Allowed", "Allow");
        state(brightBtn, Settings.System.canWrite(act), "Allowed", "Allow");
        if (testing) return;
        boolean done = Health.glTested(act);
        state(testBtn, false, "", done ? "Retest" : "Start");
        float ms = Health.glMs(act);
        String gpu = Health.prefs(act).getString("gpu", "");
        testInfo.setText(Health.lite() ? "Light mode is on" : !done ? "" : ms > 9000 ? "3D not supported"
                : (gpu.isEmpty() ? "" : gpu + ", ") + Math.round(ms) + " ms");
    }
}
