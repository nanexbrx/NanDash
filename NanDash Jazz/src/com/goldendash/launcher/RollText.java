package com.goldendash.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Region;
import android.text.Layout;
import android.text.TextPaint;
import android.widget.TextView;

/** Teks jam: hanya angka yang berubah yang bergulir ke atas, seperti odometer. */
final class RollText extends TextView {
    private String old;
    private float p = 1;
    private ValueAnimator run;

    RollText(Context c) {
        super(c);
    }

    /** s boleh berwarna; angkanya diambil dari n huruf pertama. */
    void roll(CharSequence s, int n) {
        String was = getText().toString(), now = s.toString();
        if (was.equals(now)) {
            setText(s);
            return;
        }
        if (run != null) run.cancel();
        p = 1;
        setText(s);
        // Panjang atau AM/PM berubah: letak hurufnya ikut berubah, jadi langsung diganti.
        if (!Motion.on() || !isShown() || was.length() != now.length() || !was.substring(n).equals(now.substring(n))) return;
        old = was;
        p = 0;
        run = ValueAnimator.ofFloat(0, 1);
        run.setDuration(520);
        run.setInterpolator(Motion.OUT);
        run.addUpdateListener(a -> {
            p = (float) a.getAnimatedValue();
            invalidate();
        });
        run.start();
    }

    @Override protected void onDraw(Canvas c) {
        Layout l = getLayout();
        String now = getText().toString();
        if (p >= 1 || l == null || old == null || old.length() != now.length()) {
            super.onDraw(c);
            return;
        }
        float x = getTotalPaddingLeft(), base = getTotalPaddingTop() + l.getLineBaseline(0), h = getTextSize() * 1.1f;
        c.save();
        for (int i = 0; i < now.length(); i++) if (now.charAt(i) != old.charAt(i))
            c.clipRect(x + l.getPrimaryHorizontal(i), 0, x + l.getPrimaryHorizontal(i + 1), getHeight(), Region.Op.DIFFERENCE);
        super.onDraw(c);
        c.restore();
        TextPaint t = getPaint();
        t.setColor(getCurrentTextColor());
        for (int i = 0; i < now.length(); i++) {
            if (now.charAt(i) == old.charAt(i)) continue;
            float a = x + l.getPrimaryHorizontal(i), b = x + l.getPrimaryHorizontal(i + 1);
            c.save();
            // Dipotong setinggi angkanya, supaya tidak menimpa sapaan dan tanggal.
            c.clipRect(a, base - getTextSize() * 0.8f, b, base + getTextSize() * 0.08f);
            c.drawText(old, i, i + 1, a, base - h * p, t);
            c.drawText(now, i, i + 1, a, base + h * (1 - p), t);
            c.restore();
        }
    }
}
