package com.goldendash.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Set;

/** Sisi kiri kartu lagu: QR untuk masuk Wi-Fi mobil dan untuk membuka NanDash di HP. */
final class ConnectFace extends FrameLayout {
    private static final int WIFI = 1, OPEN = 2, DONE = 3;
    private static final long LOOK = 2000;

    private final HomeActivity act;
    private final Code code;
    private final TextView wifi, open, hint, note;
    private final RingCheck check;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean shown;
    private int kind;
    private String text;
    private FrameLayout big;
    private Set<String> before;

    private final Runnable look = new Runnable() {
        @Override public void run() {
            if (!shown) return;
            refresh();
            h.postDelayed(this, LOOK);
            if (kind != WIFI) return;
            new Thread(() -> {
                final Set<String> now = Hotspot.neighbours();
                h.post(() -> joined(now));
            }, "connect-look").start();
        }
    };

    ConnectFace(HomeActivity a) {
        super(a);
        act = a;
        TextView title = Ui.add(this, Ui.text(a, 31, Ui.bold, Ui.WHITE), 24, 18, 376, 42);
        title.setText("NanDash Connect");
        TextView sub = Ui.add(this, Ui.text(a, 23, Ui.medium, 0xFFE3E4E6), 24, 58, 376, 32);
        sub.setText("Web app for any phone");
        ImageView logo = Ui.add(this, new ImageView(a), 408, 16, 76, 76);
        // ic_mark punya ruang kosong untuk ikon Android; di sini gambarnya diperbesar sampai memenuhi kotak.
        LayerDrawable mark = new LayerDrawable(new Drawable[] {Ui.round(0xFF2B2A5A, 18), a.getDrawable(R.drawable.ic_mark)});
        int out = -Ui.px(17);
        mark.setLayerInset(1, out, out, out, out);
        logo.setImageDrawable(null);
        logo.setBackground(mark);
        Ui.clip(logo, 18);
        code = Ui.add(this, new Code(a), 24, 104, 276, 276);
        code.setContentDescription("Show the code larger");
        Ui.pressable(code, 24);
        code.setOnClickListener(v -> enlarge());
        note = Ui.add(this, Ui.text(a, 26, Ui.medium, 0xFFE3E4E6), 24, 104, 276, 276);
        note.setSingleLine(false);
        note.setGravity(Gravity.CENTER);
        int p = Ui.px(20);
        note.setPadding(p, p, p, p);
        note.setBackground(Ui.round(0x14FFFFFF, 24));
        check = Ui.add(this, new RingCheck(a, 0xFF24523A), 24, 104, 276, 276);
        check.setBackground(Ui.round(0xFFE2E3E6, 24));
        check.setContentDescription("Phone connected");
        wifi = pick("Wi-Fi", 104, WIFI);
        open = pick("NanDash", 200, OPEN);
        hint = Ui.add(this, Ui.text(a, 23, Ui.medium, 0xFFD6D8DC), 320, 304, 172, 90);
        hint.setSingleLine(false);
        hint.setMaxLines(3);
    }

    private TextView pick(String s, float y, int k) {
        TextView t = Ui.add(this, Ui.text(getContext(), 26, Ui.bold, Ui.WHITE), 316, y, 168, 84);
        t.setText(s);
        t.setGravity(Gravity.CENTER);
        Ui.pressable(t, 28);
        t.setOnClickListener(v -> choose(k));
        return t;
    }

    /** Dibuka: mulai dari kode Wi-Fi bila hotspot mobil sudah diisi, selain itu langsung kode NanDash. */
    void open() {
        if (shown) return;
        shown = true;
        before = null;
        choose(Hotspot.known(act) ? WIFI : OPEN);
        h.removeCallbacks(look);
        h.postDelayed(look, LOOK);
    }

    void close() {
        if (!shown) return;
        shown = false;
        h.removeCallbacks(look);
        shrink();
        Connect.get(act).closeCode();
    }

    void paired() {
        if (!shown) return;
        shrink();
        kind = DONE;
        text = null;
        show();
        check.play();
    }

    private void choose(int k) {
        kind = k;
        text = null;
        refresh();
    }

    /** Alamat headunit bisa berubah selama kartu terbuka, misalnya hotspotnya baru dinyalakan. */
    private void refresh() {
        if (kind == DONE) return;
        // Kode Wi-Fi hanya tampil saat hotspotnya menyala; kalau mati, HP tidak akan menemukan jaringannya.
        String t = kind == WIFI ? Hotspot.known(act) && Hotspot.on(act) ? Hotspot.qr(act) : "" : url();
        if (t.equals(text)) return;
        text = t;
        code.set(t.isEmpty() ? null : Qr.of(t));
        show();
        if (big != null) {
            shrink();
            if (!t.isEmpty()) enlarge();
        }
    }

    private String url() {
        Connect c = Connect.get(act);
        // Kartu bisa dibuka sebelum server menyala sendiri setelah intro.
        c.start();
        String u = c.enabled() ? c.url() : null;
        return u == null ? "" : u;
    }

    private void show() {
        boolean done = kind == DONE, has = !done && text != null && !text.isEmpty();
        code.setVisibility(has ? VISIBLE : INVISIBLE);
        check.setVisibility(done ? VISIBLE : INVISIBLE);
        note.setVisibility(!done && !has ? VISIBLE : INVISIBLE);
        if (kind == WIFI) {
            boolean known = Hotspot.known(act);
            note.setText(known ? "Turn on the car Wi-Fi" : "Set up the car Wi-Fi");
            Ui.pressable(note, 24);
            note.setOnClickListener(v -> {
                if (known) {
                    note.setText("Turning on");
                    Hotspot.turn(act, true);
                } else {
                    Hotspot.edit(act, () -> {
                        text = null;
                        refresh();
                    });
                }
            });
        } else {
            boolean on = Connect.get(act).enabled();
            note.setText(on ? "Turn on the car hotspot" : "Turn on NanDash Connect in Settings");
            Ui.pressable(note, 24);
            note.setOnClickListener(v -> {
                if (on) Hotspot.settings(act);
                else act.go(Sidebar.SETTINGS);
            });
        }
        boolean off = has && kind == WIFI;
        hint.setOnClickListener(off ? v -> Hotspot.turn(act, false) : null);
        hint.setClickable(off);
        paint(wifi, kind == WIFI);
        paint(open, kind == OPEN);
        Motion.text(hint, done ? "Phone connected" : !has ? "Tap the box" : kind == WIFI ? "Scan to join, tap here to turn off" : "Then scan to open");
    }

    private static void paint(TextView t, boolean on) {
        t.setBackground(on ? Ui.round(0xFFDFE1E4, 28) : Ui.round(0x1AFFFFFF, 28));
        t.setTextColor(on ? 0xFF17181A : Ui.WHITE);
        t.setSelected(on);
    }

    /** Begitu ada HP baru di Wi-Fi mobil, pindah sendiri ke kode kedua. */
    private void joined(Set<String> now) {
        if (!shown || kind != WIFI || !Hotspot.on(act)) return;
        if (before == null) {
            before = now;
            return;
        }
        for (String s : now) {
            if (before.contains(s)) continue;
            choose(OPEN);
            return;
        }
    }

    // --- Kode sebesar layar, untuk penumpang belakang ---

    private void enlarge() {
        if (text == null || text.isEmpty() || big != null) return;
        big = new FrameLayout(act);
        big.setBackgroundColor(0xFF111214);
        big.setClickable(true);
        Code c = Ui.add(big, new Code(act), 96, 80, 560, 560);
        c.set(Qr.of(text));
        TextView t = Ui.add(big, Ui.text(act, 56, Ui.bold, Ui.WHITE), 720, 240, 500, 144);
        t.setSingleLine(false);
        t.setText(kind == WIFI ? "Join the car Wi-Fi" : "Open NanDash");
        TextView s = Ui.add(big, Ui.text(act, 31, Ui.medium, 0xFFC3C6CB), 720, 392, 480, 90);
        s.setSingleLine(false);
        s.setText(kind == WIFI ? "Point your camera at this code" : "Scan it, then tap the link");
        ImageView x = Ui.add(big, Ui.icon(act, R.drawable.ic_close, Ui.WHITE), 1168, 24, 88, 88);
        int p = Ui.px(24);
        x.setPadding(p, p, p, p);
        x.setContentDescription("Close");
        x.setBackground(Ui.round(0x1AFFFFFF, 28));
        Ui.pressable(x, 28);
        x.setOnClickListener(v -> shrink());
        act.over(big, this::shrink);
        if (!Motion.on()) return;
        // Tumbuh dari kode kecil di kartu.
        int[] p1 = new int[2], p2 = new int[2];
        code.getLocationInWindow(p1);
        ((View) big.getParent()).getLocationInWindow(p2);
        c.setPivotX(0);
        c.setPivotY(0);
        c.setTranslationX(p1[0] - p2[0] - Ui.px(96));
        c.setTranslationY(p1[1] - p2[1] - Ui.px(80));
        float k = code.getWidth() / (float) Ui.px(560);
        c.setScaleX(k);
        c.setScaleY(k);
        c.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(380).setInterpolator(Motion.OUT);
        big.getBackground().setAlpha(0);
        android.animation.ObjectAnimator.ofInt(big.getBackground(), "alpha", 0, 255).setDuration(220).start();
        for (View v : new View[] {t, s, x}) Motion.stagger(v, 4);
    }

    private void shrink() {
        if (big == null) return;
        big = null;
        act.over(null, null);
    }

    /** Kode QR hitam di atas perak, dengan tepi kosong yang dibutuhkan kamera. */
    private static final class Code extends View {
        private static final int QUIET = 3;
        private final Paint p = new Paint();
        private final Drawable back = Ui.round(0xFFE2E3E6, 24);
        private final Path path = new Path();
        private final Rect r = new Rect();
        private Qr qr;

        Code(Context c) {
            super(c);
            p.setColor(0xFF111111);
        }

        void set(Qr q) {
            qr = q;
            path.rewind();
            if (qr != null) {
                for (int y = 0; y < qr.size; y++) {
                    for (int x = 0; x < qr.size; x++) {
                        if (!qr.black(x, y)) continue;
                        int e = x;
                        while (e < qr.size && qr.black(e, y)) e++;
                        path.addRect(x, y, e, y + 1, Path.Direction.CW);
                        x = e;
                    }
                }
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            r.set(0, 0, getWidth(), getHeight());
            back.setBounds(r);
            back.draw(c);
            if (qr == null) return;
            // Kotak bulat piksel, supaya tepinya tajam di kamera.
            int k = Math.max(1, Math.min(getWidth(), getHeight()) / (qr.size + 2 * QUIET));
            c.save();
            c.translate((getWidth() - k * qr.size) / 2, (getHeight() - k * qr.size) / 2);
            c.scale(k, k);
            c.drawPath(path, p);
            c.restore();
        }
    }
}
