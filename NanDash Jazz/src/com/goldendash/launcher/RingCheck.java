package com.goldendash.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;

/** Cincin yang menutup, lalu berubah menjadi tanda centang. */
final class RingCheck extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path mark = new Path(), part = new Path();
    private float p = 1;

    RingCheck(Context c, int color) {
        super(c);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void play() {
        p = 1;
        invalidate();
        if (!Motion.on()) return;
        ValueAnimator a = ValueAnimator.ofFloat(0, 1);
        a.setDuration(640);
        a.setInterpolator(Motion.OUT);
        a.addUpdateListener(x -> {
            p = (float) x.getAnimatedValue();
            invalidate();
        });
        a.start();
    }

    @Override protected void onDraw(Canvas c) {
        float s = Math.min(getWidth(), getHeight()), x = getWidth() / 2f, y = getHeight() / 2f, q = s * 0.27f;
        paint.setStrokeWidth(s * 0.045f);
        r.set(x - q, y - q, x + q, y + q);
        c.drawArc(r, -90, 360 * Math.min(1, p / 0.6f), false, paint);
        float m = Math.max(0, (p - 0.5f) / 0.5f);
        if (m <= 0) return;
        mark.rewind();
        mark.moveTo(x - q * 0.45f, y + q * 0.03f);
        mark.lineTo(x - q * 0.1f, y + q * 0.38f);
        mark.lineTo(x + q * 0.48f, y - q * 0.33f);
        PathMeasure l = new PathMeasure(mark, false);
        part.rewind();
        l.getSegment(0, l.getLength() * m, part, true);
        c.drawPath(part, paint);
    }
}
