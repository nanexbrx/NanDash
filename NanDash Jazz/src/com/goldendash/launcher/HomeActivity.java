package com.goldendash.launcher;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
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
    static final int REQ_LOC = 1;
    private static final float SIDE_SHIFT = 116;

    private static boolean shown;

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root, stage;
    private ImageView backdrop;
    private Sidebar sidebar;
    private HomeScreen home;
    private AppsScreen apps;
    private SettingsScreen settings;
    private int screen = Sidebar.HOME, builtW, builtH;
    private Opening opening;
    private View cover;
    private Runnable uncover;
    private static HomeActivity current;

    /** Tema Otomatis: cek tiap menit apakah sudah waktunya berganti terang/gelap. */
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            applyTheme();
            if (opening != null) opening.beat();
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

    /**
     * Perintah ADB untuk membuka Home seperti tombol Home. Dibuka dengan nama kelasnya, Android menganggapnya aplikasi
     * biasa, dan firmware NWD menutup semua aplikasi biasa saat mobil dimatikan.
     */
    static final String OPEN = "am start -a android.intent.action.MAIN -c android.intent.category.HOME -p ";
    private static int live;

    static boolean shown() {
        return shown;
    }

    /** Layar Home yang sedang hidup, walau tertutup aplikasi lain; null bila tidak ada. */
    static HomeActivity current() {
        return current;
    }

    void volume(float v) {
        if (home != null) home.volume.move(v);
    }

    /** Tutupi seluruh layar (kode QR besar); v null: buka lagi. */
    void over(View v, Runnable close) {
        if (cover != null && stage != null) stage.removeView(cover);
        cover = v;
        uncover = close;
        // Lebih tinggi dari bar menu, yang punya bayangan sehingga digambar di atas view biasa.
        if (v != null) v.setElevation(Ui.px(30));
        if (v != null && stage != null) stage.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        live++;
        current = this;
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
        // Setelah intro, supaya tidak ikut berebut saat mobil baru menyala.
        h.postDelayed(() -> Connect.get(this).start(), 6000);
        CallMute.start(this);
    }

    @Override protected void onDestroy() {
        unregisterReceiver(tick);
        if (opening != null) opening.close();
        h.removeCallbacksAndMessages(null);
        live--;
        if (current == this) current = null;
        if (isFinishing()) reopen(getApplicationContext());
        super.onDestroy();
    }

    /** Launcher tidak pernah menutup dirinya: bila ditutup firmware, dibuka lagi selagi Android masih mengizinkannya. */
    private static void reopen(final Context c) {
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (live > 0) return;
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ResolveInfo r = c.getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (r == null || !c.getPackageName().equals(r.activityInfo.packageName)) return;
            Trail.add(c, "layar ditutup sistem, dibuka lagi");
            c.startActivity(i);
        }, 1500);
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
        cover = null;
        uncover = null;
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
        sidebar = Ui.add(stage, new Sidebar(this, this, right ? 1164 : 12, 12), right ? 1164 : 12, 12, 104, 696);
        go(screen);
    }

    /** Ikon yang ditambahkan ke pintasan terbang melengkung ke tombol Home. */
    void fly(View from, android.graphics.Bitmap icon) {
        if (stage == null || !Motion.on()) return;
        int[] a = new int[2], b = new int[2], o = new int[2];
        from.getLocationInWindow(a);
        sidebar.homeIcon().getLocationInWindow(b);
        stage.getLocationInWindow(o);
        ImageView v = new ImageView(this);
        v.setImageBitmap(icon);
        v.setElevation(Ui.px(20));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(from.getWidth(), from.getHeight());
        lp.leftMargin = a[0] - o[0];
        lp.topMargin = a[1] - o[1];
        stage.addView(v, lp);
        View to = sidebar.homeIcon();
        Motion.arc(v, b[0] + to.getWidth() / 2f - a[0] - from.getWidth() / 2f, b[1] + to.getHeight() / 2f - a[1] - from.getHeight() / 2f, 0.3f);
    }

    @Override public void go(int s) {
        boolean change = s != screen;
        screen = s;
        if (stage == null) return;
        if (s != Sidebar.APPS) apps.leave();
        home.setVisibility(s == Sidebar.HOME ? View.VISIBLE : View.GONE);
        apps.setVisibility(s == Sidebar.APPS ? View.VISIBLE : View.GONE);
        settings.setVisibility(s == Sidebar.SETTINGS ? View.VISIBLE : View.GONE);
        if (s == Sidebar.SETTINGS) settings.refresh();
        if (s == Sidebar.APPS && change) apps.enter();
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
        // Beri waktu jendela PIP terbentuk setelah tombol Home ditekan.
        h.removeCallbacks(checkVideo);
        h.postDelayed(checkVideo, 900);
        h.removeCallbacks(autoTest);
        h.postDelayed(autoTest, 14_000);
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has && opening != null) opening.focus();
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
        if (uncover != null) {
            uncover.run();
            return;
        }
        if (screen != Sidebar.HOME) go(Sidebar.HOME);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        Loc.get(this).start();
        if (settings != null) settings.refresh();
    }
}
