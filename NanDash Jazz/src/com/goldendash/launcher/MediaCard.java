package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Kartu lagu: sampul, judul, lirik sinkron, kemajuan, dan tombol pemutar. Dibalik ke kiri: NanDash Connect; ke kanan: isi playlist. */
final class MediaCard extends FrameLayout implements Media.Listener, Lyrics.Listener {
    private static final int W1 = 0xFFFFFFFF, W2 = 0xA8FFFFFF;
    private static final float LYRIC_Y = 118, LYRIC_H = 168, LYRIC_W = 460;

    private final HomeActivity act;
    private final Glow glow;
    private final ImageView art, play, prev, next, shuffle;
    /** Tiga sisi kartu: lagu yang diputar, isi playlist, dan NanDash Connect. */
    private final FrameLayout face;
    private final SongList list;
    private final ConnectFace connect;
    private final View shade;
    private final Flip flip = new Flip();
    private final Runnable back = () -> {
        if (flip.to == -1) page(0);
    };
    private int side;
    private long turnedAt;
    private final Dots dots;
    private final ProgressBar spin;
    private final TextView title, artist, line, after, pos, dur;
    private final Bar bar;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Apps.Listener appsListener = this::show;
    private boolean visible;
    private String shownLine;
    private final int slop;
    private boolean dragging;
    private float downX, downY;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            showProgress();
            if (visible && Media.get(getContext()).playing()) h.postDelayed(this, tickDelay());
        }
    };

    MediaCard(HomeActivity a) {
        super(a);
        act = a;
        Context c = a;
        setBackground(new Panel(32, 0xFF34373D, 0xFF17181B, Ui.DOCK_RIM));
        Ui.clip(this, 32);
        glow = new Glow(c);
        addView(glow, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        setForeground(new Panel(32, 0, 0, Ui.DOCK_RIM));

        face = new FrameLayout(c);
        addView(face, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        FrameLayout head = Ui.add(face, new FrameLayout(c), 14, 12, 392, 102);
        art = Ui.add(head, new ImageView(c), 8, 7, 88, 88);
        Ui.clip(art, 14);
        title = Ui.add(head, Ui.text(c, 32, Ui.bold, W1), 114, 10, 270, 42);
        artist = Ui.add(head, Ui.text(c, 24, Ui.medium, W1), 114, 54, 270, 34);
        Ui.pressable(head, 24);
        head.setContentDescription("Open music player");
        head.setOnClickListener(v -> open());
        // Suka/batal suka milik aplikasi pemutarnya, tanpa memakan tempat di kartu.
        head.setOnLongClickListener(v -> {
            Media.get(c).like();
            return true;
        });

        line = Ui.add(face, Ui.text(c, 32, Ui.bold, W1), 24, LYRIC_Y, LYRIC_W, LYRIC_H);
        line.setSingleLine(false);
        line.setMaxLines(5);
        after = Ui.add(face, Ui.text(c, 32, Ui.bold, W2), 24, LYRIC_Y, LYRIC_W, LYRIC_H);
        after.setSingleLine(false);
        after.setMaxLines(3);

        bar = Ui.add(face, new Bar(c), 24, 292, 460, 8);
        pos = Ui.add(face, Ui.text(c, 24, Ui.medium, W1), 24, 304, 160, 31);
        dur = Ui.add(face, Ui.text(c, 24, Ui.medium, W1), 324, 304, 160, 31);
        dur.setGravity(Gravity.END);

        shuffle = control(R.drawable.ic_shuffle, "Shuffle", 24, 44, v -> Media.get(c).toggleShuffle());
        prev = control(R.drawable.ic_rewind, "Previous song", 116, 56, v -> Media.get(c).prev());
        play = control(R.drawable.ic_play, "Play", 208, 72, v -> toggle());
        next = control(R.drawable.ic_forward, "Next song", 300, 56, v -> Media.get(c).next());
        spin = Ui.add(face, new ProgressBar(c), 224, 354, 60, 60);
        spin.setIndeterminateTintList(ColorStateList.valueOf(W1));
        spin.setVisibility(GONE);

        ImageView open = control(R.drawable.ic_list, "Playlist", 392, 46, v -> page(1));
        open.setAlpha(0.9f);
        ImageView qr = Ui.add(face, Ui.icon(c, R.drawable.ic_qr, W1), 418, 16, 76, 76);
        int qp = Ui.px(19);
        qr.setPadding(qp, qp, qp, qp);
        qr.setBackground(Ui.round(0x24FFFFFF, 24));
        qr.setContentDescription("NanDash Connect");
        Ui.pressable(qr, 24);
        qr.setOnClickListener(v -> page(-1));
        list = new SongList(c, () -> page(0));
        list.setVisibility(GONE);
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        connect = new ConnectFace(a);
        connect.setVisibility(GONE);
        addView(connect, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        dots = Ui.add(this, new Dots(c), 226, 427, 56, 8);
        shade = new View(c);
        shade.setBackgroundColor(0xFF000000);
        shade.setAlpha(0);
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        // Setara perspective 2200px di pratinjau; Android menghitungnya per 72 titik.
        setCameraDistance(Ui.px(2200) * getResources().getDisplayMetrics().densityDpi / 72f);
        slop = Ui.px(14);
        show();
    }

    private ImageView control(int icon, String label, float x, float size, OnClickListener click) {
        ImageView v = Ui.add(face, Ui.icon(getContext(), icon, W1), x, 338, 92, 92);
        int p = Ui.px((92 - size) / 2);
        v.setPadding(p, p, p, p);
        v.setContentDescription(label);
        Ui.pressable(v, -1);
        v.setOnClickListener(click);
        return v;
    }

    private void toggle() {
        Media m = Media.get(act);
        if (!Media.allowed(act)) open();
        else if (m.has()) m.playPause();
        else SpotifyStart.play(act, busy -> show());
    }

    private void open() {
        if (!Media.allowed(act)) {
            Ui.start(act, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            return;
        }
        Media m = Media.get(act);
        Apps.App a = m.has() ? Apps.get(act).find(m.pkg()) : null;
        if (a != null) Apps.get(act).launch(act, a);
        else Media.openPlayer(act);
    }

    private void show() {
        Media m = Media.get(act);
        boolean allowed = Media.allowed(act), has = allowed && m.has(), busy = SpotifyStart.busy();
        String t = has ? m.title() : null, r = has ? m.artist() : null;
        if (!allowed) {
            Motion.text(title, "Allow music access");
            Motion.text(artist, "Tap to give access");
        } else if (busy && !m.playing()) {
            Motion.text(title, "Starting Spotify");
            Motion.text(artist, "One moment");
        } else if (!has) {
            Motion.text(title, "Ready to play");
            Motion.text(artist, "Continue on Spotify");
        } else {
            Apps.App app = Apps.get(act).find(m.pkg());
            Motion.text(title, t != null ? t : app != null ? app.label : "Playing");
            Motion.text(artist, r != null ? r : "");
            // Diambil juga saat lirik disembunyikan, supaya lagu yang diputar online sudah tersimpan untuk offline.
            // Hanya Spotify: judul video atau radio hampir selalu mendapat lirik yang salah.
            if (SpotifyStart.PKG.equals(m.pkg())) Lyrics.get(act).want(t, r, m.duration());
            else Lyrics.get(act).want(null, null, 0);
        }
        Bitmap b = has ? m.art() : null;
        if (b != null) {
            art.setImageTintList(null);
            art.setPadding(0, 0, 0, 0);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setBackground(null);
            art.setImageBitmap(b);
        } else {
            int pad = Ui.px(19);
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.setPadding(pad, pad, pad, pad);
            art.setBackground(Ui.round(0x26FFFFFF, 14));
            art.setImageResource(R.drawable.ic_music);
            art.setImageTintList(ColorStateList.valueOf(W1));
        }
        glow.setArt(b, t + "|" + r);
        glow.run(visible && has && m.playing());

        boolean wait = busy && !m.playing();
        spin.setVisibility(wait ? VISIBLE : GONE);
        play.setVisibility(wait ? INVISIBLE : VISIBLE);
        Motion.icon(play, has && m.playing() ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(has && m.playing() ? "Pause" : "Play");
        SongList.paint(shuffle, has && m.shuffled());
        if (list.getVisibility() == VISIBLE) list.show(false);
        for (View v : new View[] {prev, next, shuffle}) {
            v.setEnabled(has);
            v.setAlpha(has ? 1f : 0.38f);
        }
        pos.setVisibility(has ? VISIBLE : INVISIBLE);
        dur.setVisibility(has ? VISIBLE : INVISIBLE);
        showProgress();
        h.removeCallbacks(tick);
        if (visible && has && m.playing()) h.postDelayed(tick, tickDelay());
    }

    private boolean synced() {
        return Ui.showLyrics(act) && Media.allowed(act) && Media.get(act).has() && Lyrics.get(act).state() == Lyrics.READY;
    }

    private void showLyrics(long p) {
        if (synced()) {
            LrcLib.Lines l = Lyrics.get(act).lines();
            int i = l.index(p);
            put(i < 0 ? "♪" : l.text[i], i + 1 < l.at.length ? l.text[i + 1] : "", false);
            return;
        }
        String msg = "";
        if (Ui.showLyrics(act) && Media.allowed(act) && Media.get(act).has()) {
            int s = Lyrics.get(act).state();
            if (s == Lyrics.LOADING) msg = "Finding lyrics";
            else if (s == Lyrics.OFFLINE) msg = "Lyrics not saved yet. Will try again online.";
            else if (s == Lyrics.NONE) msg = "No synced lyrics for this song";
        }
        put(msg, "", true);
    }

    /** Baris sekarang di atas, baris berikutnya di bawahnya hanya bila muat utuh. */
    private void put(String now, String then, boolean quiet) {
        String key = now + "\n" + then;
        if (key.equals(shownLine)) return;
        shownLine = key;
        int h1 = fit(line, now.isEmpty() && !quiet ? "♪" : now, quiet ? 27 : 32);
        line.setTextColor(quiet ? W2 : W1);
        int h2 = fit(after, then, 28), gap = Ui.px(12);
        boolean ok = !then.isEmpty() && h1 + gap + h2 <= Ui.px(LYRIC_H);
        after.setVisibility(ok ? VISIBLE : INVISIBLE);
        after.setTranslationY(h1 + gap);
    }

    private static int fit(TextView v, String s, float size) {
        v.setText(s);
        // Dikecilkan sampai cukup dua baris; yang sangat panjang tetap boleh lebih.
        for (float k = size; ; k -= 3) {
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.pxf(k));
            // TextView berukuran tetap tidak menandai dirinya berubah saat teksnya diganti, jadi tanpa ini measure()
            // mengembalikan tinggi baris sebelumnya dan baris berikutnya tertimpa.
            v.forceLayout();
            v.measure(MeasureSpec.makeMeasureSpec(Ui.px(LYRIC_W), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (v.getLineCount() <= 2 || k - 3 < size - 6) return v.getMeasuredHeight();
        }
    }

    /** Tepat di awal baris lirik berikutnya, paling lama sedetik. */
    private long tickDelay() {
        if (!synced()) return 1000;
        LrcLib.Lines l = Lyrics.get(act).lines();
        long p = Media.get(act).position();
        int n = l.index(p) + 1;
        return n < l.at.length ? Math.max(30, Math.min(1000, l.at[n] - p)) : 1000;
    }

    private void showProgress() {
        Media m = Media.get(act);
        long d = m.has() ? m.duration() : 0, p = m.has() ? m.position() : 0;
        bar.set(d > 0 ? p / (float) d : 0f);
        pos.setText(Ui.mmss(p));
        dur.setText(d > 0 ? Ui.mmss(d) : "");
        showLyrics(p);
    }

    @Override public void onMediaChanged() {
        show();
    }

    @Override public void onLyricsChanged() {
        show();
    }

    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        visible = v;
        if (v) {
            show();
        } else {
            h.removeCallbacks(tick);
            glow.run(false);
            // Dibuka lagi nanti: mulai dari lagu yang diputar.
            reset();
        }
    }

    // --- Tiga sisi kartu, dibalik seperti kartu sungguhan ---

    private final Runnable turn = new Runnable() {
        @Override public void run() {
            long now = AnimationUtils.currentAnimationTimeMillis();
            boolean done = flip.step((now - turnedAt) / 1000f);
            turnedAt = now;
            place();
            if (!done) postOnAnimation(this);
        }
    };

    /** Gambar kartu sesuai letaknya sekarang; isinya berganti saat kartu tegak lurus. */
    private void place() {
        int f = flip.face();
        if (f != side) {
            side = f;
            face.setVisibility(f == 0 ? VISIBLE : GONE);
            list.setVisibility(f == 1 ? VISIBLE : GONE);
            connect.setVisibility(f == -1 ? VISIBLE : GONE);
            glow.setAlpha(f == -1 ? 0.16f : 1f);
            if (f == 1) list.show(true);
            if (f == -1) connect.open();
            else connect.close();
            dots.set(f + 1);
        }
        float k = flip.turned();
        if (Health.lite()) return;
        setRotationY(flip.angle());
        setScaleX(1 - 0.07f * k);
        setScaleY(1 - 0.07f * k);
        shade.setAlpha(0.5f * k);
        int layer = k > 0.01f ? LAYER_TYPE_HARDWARE : LAYER_TYPE_NONE;
        if (getLayerType() != layer) setLayerType(layer, null);
    }

    private void page(int to) {
        flip.to = to;
        settle();
    }

    private void settle() {
        removeCallbacks(turn);
        if (Health.lite()) {
            flip.jump(flip.to);
            place();
            return;
        }
        turnedAt = AnimationUtils.currentAnimationTimeMillis();
        postOnAnimation(turn);
    }

    /** Langsung ke lagu tanpa gerakan. */
    private void reset() {
        removeCallbacks(turn);
        removeCallbacks(back);
        flip.jump(0);
        place();
    }

    private void paired() {
        connect.paired();
        removeCallbacks(back);
        postDelayed(back, 2400);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        return track(e);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        track(e);
        return true;
    }

    /** Benar bila jari sedang membalik kartu. Dihitung dari letak di layar, karena kartunya sendiri ikut berputar. */
    private boolean track(MotionEvent e) {
        int a = e.getActionMasked();
        float x = e.getRawX(), y = e.getRawY();
        if (a == MotionEvent.ACTION_DOWN) {
            downX = x;
            downY = y;
            dragging = false;
        } else if (a == MotionEvent.ACTION_MOVE) {
            float dx = x - downX, dy = y - downY;
            if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                dragging = true;
                removeCallbacks(turn);
                // Jarak pengenalan dikurangi supaya kartunya tidak melompat.
                flip.grab(downX + Math.signum(dx) * slop, e.getEventTime());
            }
            if (dragging) {
                flip.drag(x, getWidth(), e.getEventTime());
                if (!Health.lite()) place();
            }
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            boolean was = dragging;
            dragging = false;
            if (was) {
                flip.release(getWidth(), e.getEventTime(), a == MotionEvent.ACTION_CANCEL);
                settle();
            }
            return was;
        }
        return dragging;
    }

    /** Titik penanda sisi kartu. */
    private static final class Dots extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int at = 1;

        Dots(Context c) {
            super(c);
        }

        void set(int i) {
            at = i;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float r = getHeight() * 0.42f, y = getHeight() / 2f;
            for (int i = 0; i < 3; i++) {
                p.setColor(i == at ? W1 : 0x66FFFFFF);
                c.drawCircle(getWidth() * (0.18f + 0.32f * i), y, r, p);
            }
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Media.get(act).add(this);
        Lyrics.get(act).add(this);
        Apps.get(act).add(appsListener);
        Connect.get(act).listen(this::paired);
        show();
    }

    @Override protected void onDetachedFromWindow() {
        Media.get(act).remove(this);
        Lyrics.get(act).remove(this);
        Apps.get(act).remove(appsListener);
        reset();
        h.removeCallbacks(tick);
        glow.run(false);
        super.onDetachedFromWindow();
    }

    /** Latar bergerak pelan (2,5 gambar per detik), dihitung di thread latar. Diam di mode ringan. */
    private static final class Glow extends View {
        private static final long STEP = 400;
        private static Handler worker;

        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Rect dst = new Rect();
        private final Bitmap bmp = Bitmap.createBitmap(CoverGlow.W, CoverGlow.H, Bitmap.Config.ARGB_8888);
        private final Handler ui = new Handler(Looper.getMainLooper());
        /** Hanya disentuh dari thread latar. */
        private final CoverGlow glow = new CoverGlow();
        private String song;
        private Bitmap last;
        private boolean has, running;

        private final Runnable step = new Runnable() {
            @Override public void run() {
                if (!running) return;
                next(null);
                ui.postDelayed(this, STEP);
            }
        };

        Glow(Context c) {
            super(c);
            if (worker == null) {
                HandlerThread t = new HandlerThread("glow", Process.THREAD_PRIORITY_BACKGROUND);
                t.start();
                worker = new Handler(t.getLooper());
            }
        }

        void setArt(Bitmap art, String id) {
            if (art == last && id.equals(song)) return;
            last = art;
            song = id;
            has = art != null && !art.isRecycled();
            if (!has) {
                invalidate();
                return;
            }
            int[] px = new int[CoverGlow.ART * CoverGlow.ART];
            try {
                Bitmap s = Bitmap.createScaledBitmap(shrink(art), CoverGlow.ART, CoverGlow.ART, true);
                if (s.getConfig() != Bitmap.Config.ARGB_8888) s = s.copy(Bitmap.Config.ARGB_8888, false);
                s.getPixels(px, 0, CoverGlow.ART, 0, 0, CoverGlow.ART, CoverGlow.ART);
                next(px);
            } catch (RuntimeException e) {
                has = false;
                invalidate();
            }
        }

        /** Diperkecil bertahap, karena sekali jalan hanya mengambil sebagian piksel. */
        private static Bitmap shrink(Bitmap b) {
            if (b.getConfig() == null || b.getConfig() != Bitmap.Config.ARGB_8888) {
                Bitmap k = b.copy(Bitmap.Config.ARGB_8888, false);
                if (k != null) b = k;
            }
            while (b.getWidth() > CoverGlow.ART * 4 && b.getHeight() > CoverGlow.ART * 4)
                b = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
            return b;
        }

        private void next(final int[] art) {
            final float t = SystemClock.uptimeMillis() % 7_200_000L / 1000f;
            worker.post(() -> {
                if (art != null) glow.setArt(art);
                final int[] px = glow.frame(t);
                ui.post(() -> {
                    bmp.setPixels(px, 0, CoverGlow.W, 0, 0, CoverGlow.W, CoverGlow.H);
                    invalidate();
                });
            });
        }

        void run(boolean on) {
            on &= !Health.lite();
            if (on == running) return;
            running = on;
            ui.removeCallbacks(step);
            if (on) ui.postDelayed(step, STEP);
        }

        @Override protected void onDraw(Canvas c) {
            if (!has) return;
            dst.set(0, 0, getWidth(), getHeight());
            c.drawBitmap(bmp, null, dst, p);
        }
    }

    /** Garis kemajuan lagu. */
    static final class Bar extends View {
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float value;

        Bar(Context c) {
            super(c);
            track.setColor(0x57FFFFFF);
            fill.setColor(W1);
        }

        void set(float v) {
            v = Math.max(0f, Math.min(1f, v));
            if (v == value) return;
            value = v;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight(), r = hh / 2f;
            c.drawRoundRect(0, 0, w, hh, r, r, track);
            if (value > 0) c.drawRoundRect(0, 0, Math.max(hh, w * value), hh, r, r, fill);
        }
    }
}
