package com.goldendash.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Kaca cair: latar Home yang buram dan sedikit diperbesar seperti lewat lensa, dengan pantulan di tepi atas. Android 10
 * tidak bisa memburamkan layar langsung, jadi latarnya (gambar diam) diburamkan sekali per tema; setelah itu
 * menggambarnya semurah kartu biasa.
 */
final class Glass extends Drawable {
    private static final int BW = 80, BH = 45;
    private static final float LENS = 1.18f;
    private static Bitmap blur;
    private static boolean blurDark;

    private final float radius, x, y;
    private final Bitmap back;
    private final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG), shine = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    /** x, y: letak kacanya di layar Home, supaya yang terlihat di baliknya cocok. */
    Glass(Context c, float radius, float x, float y) {
        this.radius = radius;
        this.x = x;
        this.y = y;
        back = back(c);
        // Tanpa gambar latar, kacanya menjadi permukaan biasa yang tetap terbaca.
        tint.setColor(back == null ? Ui.OVER : Ui.dark ? 0x8026272D : 0x85D6D7DA);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Math.max(1f, Ui.pxf(1.6f)));
    }

    /** Penanda pilihan di atas kaca. */
    static Drawable thumb(float radius) {
        return Ui.dark ? new Panel(radius, 0x38FFFFFF, 0x14FFFFFF, new int[] {0x66FFFFFF, 0x2EFFFFFF, 0x14FFFFFF, 0x2EFFFFFF})
                : new Panel(radius, 0x99FFFFFF, 0x4DFFFFFF, new int[] {0xBFFFFFFF, 0x66FFFFFF, 0x33FFFFFF, 0x66FFFFFF});
    }

    private static Bitmap back(Context c) {
        if (blur != null && blurDark == Ui.dark) return blur;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            o.inScaled = false;
            Bitmap b = BitmapFactory.decodeResource(c.getResources(), Ui.dark ? R.drawable.bg_night : R.drawable.bg_day, o);
            Bitmap s = Bitmap.createScaledBitmap(b, BW, BH, true);
            int[] p = new int[BW * BH];
            s.getPixels(p, 0, BW, 0, 0, BW, BH);
            Blur.box(p, BW, BH, 3, 3);
            blur = Bitmap.createBitmap(p, BW, BH, Bitmap.Config.ARGB_8888);
            blurDark = Ui.dark;
            return blur;
        } catch (RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    @Override protected void onBoundsChange(Rect b) {
        if (back != null) {
            BitmapShader s = new BitmapShader(back, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(Ui.pxf(Ui.W) / BW, Ui.pxf(Ui.H) / BH);
            m.postTranslate(-Ui.pxf(x), -Ui.pxf(y));
            m.postScale(LENS, LENS, b.width() / 2f, b.height() / 2f);
            m.postTranslate(b.left, b.top);
            s.setLocalMatrix(m);
            image.setShader(s);
        }
        int top = Ui.dark ? 0x24FFFFFF : 0x6BFFFFFF, rim = Ui.dark ? 0x5EFFFFFF : 0xBFFFFFFF, low = Ui.dark ? 0x24FFFFFF : 0x59FFFFFF;
        shine.setShader(new LinearGradient(0, b.top, 0, b.top + b.height() * 0.3f, top, top & 0xFFFFFF, Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom, new int[] {rim, low, low, rim},
                new float[] {0, 0.3f, 0.75f, 1}, Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas c) {
        float k = Ui.pxf(radius);
        r.set(getBounds());
        if (back != null) c.drawRoundRect(r, k, k, image);
        c.drawRoundRect(r, k, k, tint);
        c.drawRoundRect(r, k, k, shine);
        float i = edge.getStrokeWidth() / 2;
        r.inset(i, i);
        c.drawRoundRect(r, k - i, k - i, edge);
    }

    @Override public void getOutline(Outline o) {
        o.setRoundRect(getBounds(), Ui.pxf(radius));
        o.setAlpha(1);
    }

    @Override public void setAlpha(int a) { }

    @Override public void setColorFilter(ColorFilter f) { }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
