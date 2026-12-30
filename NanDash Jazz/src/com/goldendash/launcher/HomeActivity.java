package com.goldendash.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * Activity HOME satu-satunya. Home, Aplikasi, dan Setelan hidup di satu "panggung" 1280×720 yang diskalakan ke layar;
 * berpindah layar cukup mengganti visibilitas. Bila tampilan gagal dibuat, diganti layar darurat (lihat Health).
 */
public final class HomeActivity extends Activity implements Sidebar.Nav {
    static final int REQ_LOC = 1, REQ_MIC = 2;
    /** Layar tambahan di luar bilah menu: tes asisten, dibuka dari tombol mic. */
    static final int LAB = 3;
    private static final float SIDE_SHIFT = 116;

    private static boolean shown;

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root, stage;
    private ImageView backdrop;
    private Sidebar sidebar;
    private HomeScreen home;
    private AppsScreen apps;
    private SettingsScreen settings;
    private LabScreen lab;
    /** Tautan dari menu Bagikan yang datang sebelum layarnya siap. */
    private String shared;
    /** Izin mikrofon diminta oleh asisten, bukan halaman tes. */
    private boolean micForVoice;
    private int screen = Sidebar.HOME, builtW, builtH;
    private Opening opening;

    /** Tema Otomatis: cek tiap menit apakah sudah waktunya berganti terang/gelap. */
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            applyTheme();
        }
    };

    /** Setelah layar terbukti lancar, tes 3D berjalan sendiri sekali; sampai lulus, petanya datar. */
    private final Runnable autoTest = () -> {
        if (home == null || Health.lite() || Health.glTested(this)) return;
        GlTest.run(this, (ok, ms, gpu) -> mapTested());
    };

    private final Runnable checkVideo = () -> {
        if (home == null) return;
        String pkg = Pip.playing(this);
        if (pkg != null) home.map.openVideo(pkg);
        else home.map.dropVideo();
    };

    static boolean shown() {
        return shown;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Health.start(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        Ui.theme(Ui.wantDark(this));
        windowColors();
        registerReceiver(tick, Clock.filter());
        if (Health.level == Health.BARE) {
            setContentView(new BareScreen(this));
            return;
        }
        root = new FrameLayout(this) {
            @Override protected void onSizeChanged(final int w, final int h, int ow, int oh) {
                super.onSizeChanged(w, h, ow, oh);
                if (w > 0 && h > 0) post(() -> build(w, h));
            }
        };
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        showBackdrop();
        root.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        opening = new Opening(this, root, h);
        if (!Loc.allowed(this)) askLocation();
        if (b == null) share(getIntent());
    }

    @Override protected void onDestroy() {
        unregisterReceiver(tick);
        if (opening != null) opening.close();
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    String version() {
        try {
            return "NanDash " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    void playIntro() {
        if (opening != null) opening.replay();
    }

    private void showBackdrop() {
        try {
            backdrop.setImageResource(Ui.dark ? R.drawable.bg_night : R.drawable.bg_day);
        } catch (RuntimeException | OutOfMemoryError e) {
            // Latar hanya hiasan: tanpa gambar, warna jendela yang terlihat.
            backdrop.setImageDrawable(null);
        }
    }

    // --- Pilihan dari Setelan ---

    void changeTheme(String t) {
        Ui.setThemePref(this, t);
        applyTheme();
        if (settings != null) settings.refresh();
    }

    /** Ganti ke tema yang seharusnya aktif, bila berbeda: ganti latar dan bangun ulang semua layar. */
    void applyTheme() {
        boolean d = Ui.wantDark(this);
        if (d == Ui.dark) return;
        Ui.theme(d);
        windowColors();
        if (root == null) return;
        showBackdrop();
        if (stage != null) rebuild();
    }

    private void windowColors() {
        getWindow().setBackgroundDrawable(new ColorDrawable(Ui.WINDOW));
        getWindow().setNavigationBarColor(Ui.WINDOW);
    }

    void askLocation() {
        requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
    }

    void changeSidebar(boolean right) {
        if (right == Ui.sidebarRight(this)) return;
        Ui.setSidebarRight(this, right);
        rebuild();
    }

    void changeSpeed(boolean show) {
        if (show == Ui.showSpeed(this)) return;
        Ui.setShowSpeed(this, show);
        rebuild();
    }

    void changeClock(boolean h24) {
        if (h24 == Ui.clock24(this)) return;
        Ui.setClock24(this, h24);
        rebuild();
    }

    void listen() {
        if (home == null) return;
        if (screen != Sidebar.HOME) go(Sidebar.HOME);
        home.voice.open();
    }

    void askMic() {
        micForVoice = true;
        requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQ_MIC);
    }

    void mapChanged() {
        if (home != null) home.map.rebuild();
    }

    void mapTested() {
        if (home != null) home.map.retry();
        if (settings != null) settings.refresh();
    }

    // --- Tampilan ---

    void rebuild() {
        builtW = builtH = 0;
        // Ditunda sampai kejadian sentuh selesai, karena tombol yang ditekan ikut dibuang.
        h.post(() -> build(root.getWidth(), root.getHeight()));
    }

    /** Bangun seluruh tampilan untuk ukuran layar ini (sekali saat mulai, lagi hanya bila ada yang berubah). */
    private void build(int w, int hh) {
        if (w == builtW && hh == builtH || w <= 0 || hh <= 0 || isDestroyed()) return;
        builtW = w;
        builtH = hh;
        Ui.init(w, hh);
        if (stage != null) root.removeView(stage);
        stage = new FrameLayout(this);
        // Di atas latar, di bawah intro.
        root.addView(stage, 1, new FrameLayout.LayoutParams(Ui.px(Ui.W), Ui.px(Ui.H), Gravity.CENTER));
        // Layar ditata untuk menu di kiri; menu di kanan menggeser isinya ke kiri.
        boolean right = Ui.sidebarRight(this);
        float off = right ? -SIDE_SHIFT : 0;
        home = Ui.add(stage, new HomeScreen(this), off, 0, Ui.W, Ui.H);
        apps = Ui.add(stage, new AppsScreen(this), off, 0, Ui.W, Ui.H);
        settings = Ui.add(stage, new SettingsScreen(this), off, 0, Ui.W, Ui.H);
        lab = Ui.add(stage, new LabScreen(this), off, 0, Ui.W, Ui.H);
        sidebar = Ui.add(stage, new Sidebar(this, this), right ? 1164 : 12, 12, 104, 696);
        go(screen);
        openShared();
    }

    private void share(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction())) return;
        shared = i.getStringExtra(Intent.EXTRA_TEXT);
        openShared();
    }

    private void openShared() {
        if (shared == null || lab == null) return;
        String s = shared;
        shared = null;
        go(LAB);
        lab.add(s);
    }

    @Override public void go(int s) {
        screen = s;
        if (stage == null) return;
        if (s != Sidebar.APPS) apps.hideKeyboard();
        home.setVisibility(s == Sidebar.HOME ? View.VISIBLE : View.GONE);
        apps.setVisibility(s == Sidebar.APPS ? View.VISIBLE : View.GONE);
        settings.setVisibility(s == Sidebar.SETTINGS ? View.VISIBLE : View.GONE);
        lab.setVisibility(s == LAB ? View.VISIBLE : View.GONE);
        if (s == Sidebar.SETTINGS) settings.refresh();
        if (s == LAB) lab.refresh();
        sidebar.select(s);
    }

    @Override protected void onResume() {
        super.onResume();
        shown = true;
        Health.visible(true);
        applyTheme();
        if (root == null) return;
        opening.resume();
        Loc.get(this).start();
        Media.get(this).start();
        if (settings != null) settings.refresh();
        if (screen == LAB && lab != null) lab.refresh();
        // Beri waktu jendela PIP terbentuk setelah tombol Home ditekan.
        h.removeCallbacks(checkVideo);
        h.postDelayed(checkVideo, 900);
        h.removeCallbacks(autoTest);
        h.postDelayed(autoTest, 14_000);
    }

    @Override protected void onPause() {
        // Aplikasi lain tampil (navigasi, telepon, dialog izin): intro tidak boleh menghalangi.
        if (opening != null) opening.pause();
        shown = false;
        Health.visible(false);
        h.removeCallbacks(checkVideo);
        h.removeCallbacks(autoTest);
        Loc.get(this).stop();
        super.onPause();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (opening != null) opening.home();
        // Tombol HOME ditekan saat launcher sudah di depan: kembali ke layar Home.
        if (Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(Intent.CATEGORY_HOME)) go(Sidebar.HOME);
        share(i);
        demo(i);
    }

    /** Simulasi mobil berjalan untuk menguji beban sambil parkir: am start ... --ei demo 1 (atau 2 dengan navigasi). */
    private void demo(Intent i) {
        final int mode = i == null ? 0 : i.getIntExtra("demo", 0);
        if (mode == 0) return;
        final Drive d = new Drive(this, mode == 2);
        h.post(new Runnable() {
            @Override public void run() {
                if (shown && d.step()) h.postDelayed(this, 1000);
                else d.end();
            }
        });
    }

    @Override public void onBackPressed() {
        if (opening != null && opening.skip()) return;
        if (screen != Sidebar.HOME) go(Sidebar.HOME);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        if (code == REQ_MIC) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED, voice = micForVoice;
            micForVoice = false;
            if (ok && voice) listen();
            else if (ok && lab != null) lab.mic();
            return;
        }
        Loc.get(this).start();
        if (settings != null) settings.refresh();
    }
}
