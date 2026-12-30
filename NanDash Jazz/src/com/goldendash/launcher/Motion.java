package com.goldendash.launcher;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Gerak kecil yang dipakai di seluruh layar, sama dengan di NanSplit dan NanDash Connect. Hanya menggerakkan letak,
 * ukuran, dan kejernihan view, jadi tidak menata ulang layar. Di mode ringan semuanya langsung jadi.
 */
final class Motion {
    static final Interpolator OUT = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    /** Teks atau gambar yang sedang dituju; ada isinya hanya selama pergantian berjalan. */
    private static final Map<View, Object> next = new WeakHashMap<>();
    private static final Map<ImageView, Integer> icons = new WeakHashMap<>();

    private Motion() { }

    static boolean on() {
        return !Health.lite() && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled());
    }

    /** Tombol memipih sedikit saat ditekan dan kembali saat dilepas; yang lebar bergerak lebih sedikit. */
    static void squash(View v) {
        if (!on()) return;
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        boolean wide = lp == null || lp.width < 0 || lp.width > Ui.px(240);
        StateListAnimator s = new StateListAnimator();
        s.addState(new int[] {android.R.attr.state_pressed}, scale(v, wide ? 1.008f : 1.04f, wide ? 0.97f : 0.92f, 110));
        s.addState(new int[0], scale(v, 1, 1, 240));
        v.setStateListAnimator(s);
    }

    private static AnimatorSet scale(View v, float x, float y, long ms) {
        AnimatorSet a = new AnimatorSet();
        a.playTogether(ObjectAnimator.ofFloat(v, View.SCALE_X, x), ObjectAnimator.ofFloat(v, View.SCALE_Y, y));
        a.setDuration(ms);
        a.setInterpolator(OUT);
        return a;
    }

    /** Ganti teks: yang lama memudar, yang baru muncul. Bila diganti lagi di tengah jalan, teks terakhir yang tampil. */
    static void text(final TextView v, String s) {
        if (next.containsKey(v)) {
            next.put(v, s);
            return;
        }
        if (s.contentEquals(v.getText())) return;
        if (!on() || !v.isShown() || v.length() == 0) {
            v.setText(s);
            return;
        }
        next.put(v, s);
        v.animate().alpha(0).translationY(-Ui.pxf(5)).setStartDelay(0).setDuration(110).setInterpolator(OUT).withEndAction(() -> {
            Object t = next.remove(v);
            if (t != null) v.setText((String) t);
            v.setTranslationY(Ui.pxf(6));
            v.animate().alpha(1).translationY(0).setDuration(200).setInterpolator(OUT);
        });
    }

    /** Ganti ikon: yang lama memudar, yang baru muncul. */
    static void icon(final ImageView v, int res) {
        Integer old = icons.put(v, res);
        if (old != null && old == res) return;
        if (next.containsKey(v)) return;
        if (old == null || !on() || !v.isShown()) {
            v.setImageResource(res);
            return;
        }
        next.put(v, res);
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(220);
        // Hanya gambarnya yang diubah: ukuran dan kejernihan tombolnya sudah dipakai tekanan dan keadaan mati.
        a.addUpdateListener(x -> {
            float p = (float) x.getAnimatedValue();
            if (p >= 0.45f && next.remove(v) != null) v.setImageResource(icons.get(v));
            v.setImageAlpha(Math.round(255 * Math.min(1, Math.abs(p - 0.45f) / 0.45f)));
        });
        a.start();
    }

    /** Masuk berurutan: tiap view naik sedikit sambil muncul. */
    static void stagger(View v, int i) {
        still(v);
        if (!on()) return;
        v.setAlpha(0);
        v.setTranslationY(Ui.pxf(20));
        v.animate().alpha(1).translationY(0).setStartDelay(Math.min(i, 14) * 24L).setDuration(260).setInterpolator(OUT);
    }

    static void still(View v) {
        v.animate().cancel();
        v.setAlpha(1);
        v.setTranslationY(0);
    }

    /** Terbang melengkung dari satu titik ke titik lain sambil mengecil, lalu dibuang dari induknya. */
    static void arc(final View v, float dx, float dy, float small) {
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(520);
        a.setInterpolator(new PathInterpolator(0.4f, 0f, 0.3f, 1f));
        float lift = Ui.pxf(150);
        a.addUpdateListener(x -> {
            float p = (float) x.getAnimatedValue(), k = 1 + (small - 1) * p;
            v.setTranslationX(dx * p);
            v.setTranslationY(dy * p - lift * 4 * p * (1 - p));
            v.setScaleX(k);
            v.setScaleY(k);
            v.setAlpha(p < 0.8f ? 1 : (1 - p) * 5);
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            }
        });
        a.start();
    }
}
