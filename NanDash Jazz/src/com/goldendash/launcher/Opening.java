package com.goldendash.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Kapan intro tampil: saat headunit booting, dan saat bangun dari tidur karena mobil dinyalakan lagi.
 * Mematikan layar sebentar lewat tombol bukan tidur. Apa pun yang gagal, Home tidak boleh tetap tertutup.
 */
final class Opening {
    /** Siaran firmware NWD saat ACC dimatikan dan dinyalakan; dipakai juga oleh aplikasi Bluetooth bawaannya. */
    private static final String SLEEP = "com.nwd.ACTION_OS_SLEEP", WAKE = "com.nwd.ACTION_OS_WAKE_UP";
    /**
     * Status mobil yang dicatat firmware NWD di setelan sistem. Di HU ini mematikan kontak tidak mengirim siaran layar
     * mati maupun siaran tidur di atas; Android tetap menganggap layarnya menyala.
     */
    private static final String CAR = "mcu_state", CAR_CHANGED = "com.nwd.action.ACTION_MCU_STATE_CHANGE";
    private static final int CAR_ON = 1, CAR_OFF = 3;
    /** Lampu layar menyala sekitar setengah detik setelah status mobil berubah. */
    private static final long LIT = 700;
    /** Lebih singkat dari ini: hanya listrik yang terputus sesaat waktu starter diputar. */
    private static final long CRANK = 8000;
    /** Batas menunggu giliran tampil: firmware sering membuka Zlink atau aplikasi terakhir dulu setelah mobil dinyalakan. */
    private static final long WAIT = 120_000;
    /** Kapan Home dipanggil ke depan bila masih tertutup aplikasi lain. */
    private static final long[] CALL = {3500, 9000};
    /** Tanpa kabar selama ini, padahal biasanya tiap menit: aplikasinya ditutup sistem selagi mobil mati. */
    private static final long SILENT = 3 * 60_000L;
    /** Booting lebih lama dari ini berarti aplikasinya yang baru dipasang atau dibuka ulang. */
    private static final long BOOT_WITHIN = 5 * 60_000L;
    /** Tidur sungguhan minimal selama ini; layar mati selama ini sambil diam juga dianggap mobil ditinggal. */
    private static final long SLEPT = 5000, PARKED = 10 * 60_000L;
    private static final int MOVING_KMH = 5;

    private final Activity act;
    private final FrameLayout root;
    private final Handler h;
    private final SharedPreferences prefs;
    private Intro intro;
    /** Gelap sampai gambar pertama siap, supaya Home tidak berkedip dulu. */
    private View curtain;
    /** Batas akhir intro boleh mulai; 0 = tidak ada yang ditunggu. */
    private long until;
    /** Saat layar mati: jam sejak booting, dan lama tidur HU sampai saat itu; 0 = layar menyala. */
    private long offAt, offSlept;
    private boolean signal, dark, booted, front, begun;
    /** Kapan intro terakhir ditunggu dan mulai: sinyal bangun yang menyusul tidak boleh memutarnya dua kali. */
    private long lastDue = -60_000, begunAt;
    private int cuts, calls;
    /** Lama tidur HU saat terakhir diperiksa. */
    private long base;
    /** Status mobil terakhir; -1 bila firmware-nya tidak mencatat. */
    private int car;
    private final Runnable readCar = this::readCar, lit = this::lit;
    private final ContentObserver carWatch;

    private final Runnable late = this::end, call = this::call;
    /** Cadangan bila siaran layar menyala tidak pernah datang. Berhenti sendiri selama HU tidur. */
    private final Runnable check = new Runnable() {
        @Override public void run() {
            if (offAt == 0 || !dark) return;
            if (awake()) woke();
            else h.postDelayed(this, 2000);
        }
    };

    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) off();
            else if (SLEEP.equals(a)) mark();
            else if (CAR_CHANGED.equals(a)) h.postDelayed(readCar, 300);
            else if (WAKE.equals(a)) {
                mark();
                if (awake()) woke();
            } else if (Intent.ACTION_SCREEN_ON.equals(a)) woke();
        }
    };

    Opening(Activity act, FrameLayout root, Handler h) {
        this.act = act;
        this.root = root;
        this.h = h;
        prefs = act.getSharedPreferences("ui", Context.MODE_PRIVATE);
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(SLEEP);
        f.addAction(WAKE);
        f.addAction(CAR_CHANGED);
        act.registerReceiver(power, f);
        car = car();
        carWatch = new ContentObserver(h) {
            @Override public void onChange(boolean self) {
                readCar();
            }
        };
        act.getContentResolver().registerContentObserver(Settings.System.getUriFor(CAR), false, carWatch);
        int boot = Settings.Global.getInt(act.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        long now = SystemClock.elapsedRealtime(), alive = prefs.getLong("introAlive", 0), before = prefs.getLong("introBase", 0);
        base = slept();
        if (boot != prefs.getInt("introBoot", -1) || now < alive) {
            prefs.edit().putInt("introBoot", boot).remove("introOff").apply();
            Trail.add(act, "booting " + boot + ", " + now / 1000 + " s lalu");
            if (now < BOOT_WITHIN) expect(true);
        } else if (prefs.getLong("introOff", 0) > 0) {
            // Aplikasi sempat ditutup sistem selagi HU tidur.
            offAt = prefs.getLong("introOff", 0);
            offSlept = prefs.getLong("introSlept", 0);
            signal = prefs.getBoolean("introSignal", false);
            if (awake()) woke();
        } else if (alive > 0 && (base - before > SLEPT || now - alive > SILENT)) {
            // Ditutup sistem sebelum sempat mencatat layar mati.
            Trail.add(act, "dibuka lagi setelah " + (now - alive) / 1000 + " s, tidur " + (base - before) / 1000 + " s, intro");
            expect(false);
        }
        beat();
    }

    /** Dipanggil tiap menit dan tiap tampil: tidur yang tidak disertai siaran apa pun tetap ketahuan dari selisih jamnya. */
    void beat() {
        long s = slept();
        boolean unseen = offAt == 0 && s - base > SLEPT && awake() && SystemClock.elapsedRealtime() - lastDue > 30_000;
        if (unseen) Trail.add(act, "bangun tanpa siaran, tidur " + (s - base) / 1000 + " s, intro");
        base = s;
        prefs.edit().putLong("introAlive", SystemClock.elapsedRealtime()).putLong("introBase", s).apply();
        if (!unseen) return;
        expect(false);
        play();
    }

    void close() {
        act.unregisterReceiver(power);
        act.getContentResolver().unregisterContentObserver(carWatch);
        h.removeCallbacks(check);
        h.removeCallbacks(readCar);
        h.removeCallbacks(lit);
        end();
    }

    void resume() {
        front = true;
        h.removeCallbacks(call);
        if (dark && awake()) woke();
        beat();
        play();
    }

    /** Layar ini kembali menerima sentuhan: intro yang tadi tertahan layar lain mendapat giliran. */
    void focus() {
        if (until > 0 && intro == null) play();
    }

    /** Layar lain tampil (navigasi, telepon, kamera mundur): intro tidak boleh menghalangi. */
    void pause() {
        front = false;
        if (intro != null) cutOff(begun);
    }

    /** Benar bila memang ada intro yang dilewati. */
    boolean skip() {
        if (intro == null || !begun) return false;
        intro.skip();
        return true;
    }

    /** Tombol HOME. Sesaat setelah HU bangun, sistem sendiri yang sering mengirimnya; itu bukan permintaan melewati. */
    void home() {
        if (begun && SystemClock.uptimeMillis() - begunAt > 1500) skip();
    }

    /** Dari Settings. */
    void replay() {
        if (intro != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        cuts = 2;
        show(false);
    }

    // --- Tidur dan bangun ---

    /** Lama HU tidur sungguhan sejak booting: jam yang satu ikut berhenti saat prosesornya tidur, yang lain tidak. */
    private static long slept() {
        return SystemClock.elapsedRealtime() - SystemClock.uptimeMillis();
    }

    private boolean awake() {
        return car != CAR_OFF && ((PowerManager) act.getSystemService(Context.POWER_SERVICE)).isInteractive();
    }

    private int car() {
        return Settings.System.getInt(act.getContentResolver(), CAR, -1);
    }

    private void readCar() {
        int now = car(), was = car;
        if (now == was) return;
        car = now;
        Trail.add(act, "mobil " + was + " ke " + now);
        h.removeCallbacks(lit);
        if (now == CAR_OFF) {
            mark();
            // Gelap sejak sekarang supaya Home tidak berkedip dulu saat lampu layar menyala.
            if (offAt != 0 && until == 0 && intro == null && allowed()) {
                darken();
                lateAfter(5 * 60_000L);
            }
        } else if (now == CAR_ON && was == CAR_OFF) {
            h.postDelayed(lit, LIT);
        }
    }

    private void lit() {
        if (car == CAR_OFF) return;
        if (offAt != 0 && SystemClock.elapsedRealtime() - offAt < CRANK) {
            offAt = 0;
            signal = dark = false;
            prefs.edit().remove("introOff").apply();
            end();
            return;
        }
        woke();
        if (until == 0 && intro == null) raise();
    }

    private void off() {
        end();
        dark = true;
        if (offAt == 0) {
            offAt = SystemClock.elapsedRealtime();
            offSlept = slept();
        }
        save();
        if (allowed()) darken();
        h.removeCallbacks(check);
        h.postDelayed(check, 2000);
    }

    /** Firmware bilang mobil dimatikan atau dinyalakan. Siarannya bisa datang sebelum atau sesudah layarnya. */
    private void mark() {
        if (until > 0 || intro != null || SystemClock.elapsedRealtime() - lastDue < 30_000) return;
        signal = true;
        if (offAt == 0) {
            offAt = SystemClock.elapsedRealtime();
            offSlept = slept();
        }
        save();
    }

    private void save() {
        prefs.edit().putLong("introOff", offAt).putLong("introSlept", offSlept).putBoolean("introSignal", signal).apply();
    }

    private void woke() {
        if (offAt == 0) return;
        long black = SystemClock.elapsedRealtime() - offAt, slept = slept() - offSlept;
        boolean due = signal || slept > SLEPT || black > PARKED;
        Trail.add(act, "bangun: layar mati " + black / 1000 + " s, tidur " + slept / 1000 + " s, sinyal " + signal + (due ? ", intro" : "")
                + (front ? "" : ", tertutup aplikasi lain"));
        offAt = 0;
        base = slept();
        signal = dark = false;
        h.removeCallbacks(check);
        prefs.edit().remove("introOff").apply();
        if (!due) {
            end();
            return;
        }
        expect(false);
        play();
    }

    // --- Menampilkan ---

    private boolean allowed() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Ui.intro(act) && Health.level == Health.FULL;
    }

    private void expect(boolean boot) {
        if (!allowed()) {
            Trail.add(act, "intro tidak boleh tampil: pilihan " + Ui.intro(act) + ", mode " + Health.level);
            end();
            return;
        }
        booted = boot;
        lastDue = SystemClock.elapsedRealtime();
        cuts = 0;
        until = SystemClock.uptimeMillis() + WAIT;
        waitUntilLate();
        calls = 0;
        h.removeCallbacks(call);
        h.postDelayed(call, CALL[0]);
    }

    /**
     * Aplikasi lain dibuka firmware lebih dulu: Home dipanggil ke depan lewat ADB headunit. Yang di depan diperiksa dulu;
     * kamera mundur, telepon, dan layar bawaan lain milik firmware tidak pernah ditutupi.
     */
    private void call() {
        if (until == 0 || front || intro != null || !awake()) return;
        if (Loc.get(act).speedKmh() > MOVING_KMH || !LocalAdb.debuggingOn(act)) return;
        if (++calls < CALL.length) h.postDelayed(call, CALL[calls] - CALL[calls - 1]);
        LocalAdb.run(act, "dumpsys activity activities | grep -m1 mResumedActivity", null, (r, out) -> h.post(() -> {
            String top = r == LocalAdb.DONE ? resumed(out) : null;
            boolean ok = top != null && mayCover(top) && until > 0 && !front && Loc.get(act).speedKmh() <= MOVING_KMH;
            Trail.add(act, "intro menunggu, di depan " + (top == null ? "tidak diketahui (adb " + r + ")" : top) + (ok ? ", Home dipanggil" : ""));
            if (ok) LocalAdb.run(act, HomeActivity.OPEN + act.getPackageName(), null, (r2, o2) -> { });
        }));
    }

    /** "mResumedActivity: ActivityRecord{ec09b6 u0 paket/.Layar t254}" menjadi "paket"; null bila bentuknya lain. */
    static String resumed(String s) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("ActivityRecord\\{\\S+ u\\d+ ([\\w.]+)/").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    private boolean mayCover(String pkg) {
        return !pkg.startsWith("com.nwd.") && !pkg.startsWith("com.android.") && !pkg.contains("camera") && !pkg.contains("360")
                && !pkg.equals(act.getPackageName()) && Apps.get(act).find(pkg) != null;
    }

    private void waitUntilLate() {
        darken();
        h.removeCallbacks(late);
        h.postDelayed(late, until - SystemClock.uptimeMillis());
    }

    private void play() {
        if (until == 0 || intro != null || !front || !awake()) return;
        // Mobil sudah berjalan: peta lebih penting.
        if (SystemClock.uptimeMillis() > until || Loc.get(act).speedKmh() > MOVING_KMH) {
            end();
            return;
        }
        show(booted);
    }

    /**
     * Volume sering tertinggal tinggi dari perjalanan sebelumnya, padahal pintu masih terbuka saat mobil dinyalakan.
     * Di atas 50% intro dikecilkan sekitar 1,5 dB tiap langkah knob, jadi kerasnya kira-kira tetap.
     */
    static float gain(float volume) {
        return (float) Math.pow(10, -60 * Math.max(0, volume - 0.5f) / 20);
    }

    private void show(boolean boot) {
        boolean quiet = !Ui.introSound(act) || ((AudioManager) act.getSystemService(Context.AUDIO_SERVICE)).isMusicActive();
        float gain = quiet ? 0 : gain(SliderCard.volumeNow(act));
        begun = false;
        final Intro[] self = new Intro[1];
        self[0] = intro = new Intro(act, gain, boot, new Intro.Events() {
            @Override public void introShown() {
                if (intro != self[0]) return;
                lateAfter(10_000);
                raise();
            }

            @Override public void introStarted() {
                if (intro != self[0]) return;
                begun = true;
                begunAt = SystemClock.uptimeMillis();
                lateAfter(9000);
            }

            @Override public void introEnded(boolean complete, boolean started) {
                if (intro != self[0]) return;
                if (complete) Trail.add(act, "intro tampil");
                if (complete) end();
                else if (started) cutOff(true);
                else blocked();
            }
        });
        darken();
        root.addView(intro, fill());
        // Gambar pertama tidak kunjung muncul: langsung ke Home.
        lateAfter(4000);
    }

    /** Tertutup layar lain: diulang dari awal hanya bila layar ini cepat kembali, seperti saat layar bawaan HU lewat sebentar. */
    private void cutOff(boolean started) {
        Intro i = intro;
        intro = null;
        if (i != null) root.removeView(i);
        long now = SystemClock.uptimeMillis();
        if (started) until = Math.min(until, now + 5000);
        if (until <= now || ++cuts > 2) {
            end();
            return;
        }
        waitUntilLate();
        // Hanya kehilangan fokus sebentar, tanpa pause: tidak ada resume yang akan memanggilnya lagi.
        if (front) h.postDelayed(this::play, 300);
    }

    /** Tidak pernah mendapat giliran karena tertutup layar lain: Home dibuka dulu, intro menyusul saat layarnya kembali. */
    private void blocked() {
        Trail.add(act, "intro tertahan layar lain");
        Intro i = intro;
        intro = null;
        if (i != null) root.removeView(i);
        if (++cuts > 2 || SystemClock.uptimeMillis() > until) {
            end();
            return;
        }
        raise();
        lateAfter(until - SystemClock.uptimeMillis());
    }

    private void lateAfter(long ms) {
        h.removeCallbacks(late);
        h.postDelayed(late, ms);
    }

    private void end() {
        until = 0;
        h.removeCallbacks(late);
        h.removeCallbacks(call);
        raise();
        Intro i = intro;
        intro = null;
        if (i != null) root.removeView(i);
    }

    private void darken() {
        if (curtain != null) return;
        curtain = new View(act);
        curtain.setBackgroundColor(Intro.BLACK);
        // Disentuh selagi gelap: langsung ke Home.
        curtain.setOnClickListener(v -> end());
        root.addView(curtain, fill());
    }

    private void raise() {
        if (curtain != null) root.removeView(curtain);
        curtain = null;
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
