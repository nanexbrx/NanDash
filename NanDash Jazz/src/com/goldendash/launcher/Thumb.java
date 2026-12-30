package com.goldendash.launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.AnimationUtils;

/** Penanda pilihan yang meluncur ke pilihan berikutnya, memanjang sesuai kecepatannya seperti tetes cairan. */
final class Thumb extends View {
    private final boolean vertical;
    private final Spring s = new Spring(17, 0.4f);
    private boolean placed, held;
    private long last;

    private final Runnable run = new Runnable() {
        @Override public void run() {
            long now = AnimationUtils.currentAnimationTimeMillis();
            boolean done = s.step((now - last) / 1000f);
            last = now;
            place();
            if (!done) postOnAnimation(this);
        }
    };

    Thumb(Context c, boolean vertical, Drawable look) {
        super(c);
        this.vertical = vertical;
        setBackground(look);
    }

    /** Pindah ke letak ini (piksel dari tempat asal); yang pertama langsung, tanpa gerakan. */
    void go(float x) {
        held = false;
        removeCallbacks(run);
        if (!placed || !Motion.on() || !isAttachedToWindow()) {
            placed = true;
            s.jump(x);
            place();
            return;
        }
        s.to = x;
        last = AnimationUtils.currentAnimationTimeMillis();
        postOnAnimation(run);
    }

    /** Ikuti jari. */
    void hold(float x) {
        removeCallbacks(run);
        held = true;
        s.jump(x);
        place();
    }

    private void place() {
        float k = held ? 0 : Math.min(0.16f, Math.abs(s.speed) / Ui.pxf(1) / 14000), grow = held ? 1.05f : 1;
        if (vertical) setTranslationY(s.at);
        else setTranslationX(s.at);
        setScaleX(grow * (vertical ? 1 - k : 1 + k));
        setScaleY(grow * (vertical ? 1 + k : 1 - k));
    }
}
