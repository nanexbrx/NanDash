package com.goldendash.launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Permukaan kartu: gradasi satin dengan tepi krom tipis yang terang di sudut kiri atas dan kanan bawah. */
final class Panel extends Drawable {
    private final float radius;
    private final int top, bottom;
    private final int[] rim;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    /** radius < 0 = lingkaran; rim null = tanpa tepi. */
    Panel(float radius, int top, int bottom, int[] rim) {
        this.radius = radius;
        this.top = top;
        this.bottom = bottom;
        this.rim = rim;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, Ui.pxf(1.8f)));
    }

    @Override protected void onBoundsChange(Rect b) {
        fill.setShader(new LinearGradient(b.left + b.width() * 0.4f, b.top, b.left + b.width() * 0.6f, b.bottom,
                top, bottom, Shader.TileMode.CLAMP));
        if (rim != null) edge.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, rim,
                new float[] {0f, 0.26f, 0.6f, 1f}, Shader.TileMode.CLAMP));
    }

    private float radius(Rect b) {
        float max = Math.min(b.width(), b.height()) / 2f;
        return radius < 0 ? max : Math.min(max, Ui.pxf(radius));
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float k = radius(b);
        r.set(b);
        c.drawRoundRect(r, k, k, fill);
        if (rim == null) return;
        float i = edge.getStrokeWidth() / 2;
        r.inset(i, i);
        c.drawRoundRect(r, k - i, k - i, edge);
    }

    @Override public void getOutline(Outline o) {
        o.setRoundRect(getBounds(), radius(getBounds()));
        o.setAlpha(1f);
    }

    @Override public void setAlpha(int a) {
        fill.setAlpha(a);
        edge.setAlpha(a);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter f) {
        fill.setColorFilter(f);
        edge.setColorFilter(f);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
