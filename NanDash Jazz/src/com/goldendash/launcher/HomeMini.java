package com.goldendash.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.util.Calendar;

/** Contoh kecil layar Home di Setelan: digambar dari pilihan yang tersimpan, dengan letak kartu yang sama seperti aslinya. */
final class HomeMini extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private float k, dx;

    HomeMini(Context c) {
        super(c);
        setContentDescription("Home preview");
    }

    private void box(Canvas c, float x, float y, float w, float h, float round, int color) {
        r.set((x + dx) * k, y * k, (x + dx + w) * k, (y + h) * k);
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        c.drawRoundRect(r, round * k, round * k, p);
    }

    private void text(Canvas c, String s, float size, float x, float y, int color) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTypeface(Ui.medium);
        p.setTextSize(size * k);
        c.drawText(s, (x + dx) * k, y * k, p);
    }

    @Override protected void onDraw(Canvas c) {
        Context x = getContext();
        k = getWidth() / Ui.W;
        dx = 0;
        boolean right = Ui.sidebarRight(x);
        int card = Ui.CARD_T | 0xFF000000, faint = Ui.OFF;
        box(c, 0, 0, Ui.W, Ui.H, 36, Ui.WINDOW);
        float bar = right ? 1164 : 12;
        box(c, bar, 12, 104, 696, 44, Ui.dark ? 0xFF33353B : 0xFFC2C4C8);
        box(c, bar + 6, 78, 92, 116, 38, Ui.dark ? 0x2EFFFFFF : 0x73FFFFFF);
        for (int i = 0; i < 5; i++) box(c, bar + 30, 104 + i * 122, 44, 44, 12, i == 0 ? Ui.BAR_ON : faint);
        dx = right ? -116 : 0;

        box(c, 128, 12, 620, 440, 32, card);
        map(c, x, faint);
        if (Ui.showSpeed(x)) {
            text(c, "0", 92, 160, 120, Ui.TEXT);
            text(c, "km/h", 34, 226, 120, Ui.TEXT2);
        }

        box(c, 760, 12, 508, 440, 32, card);
        box(c, 784, 36, 88, 88, 18, faint);
        box(c, 892, 48, 250, 22, 11, Ui.TEXT);
        box(c, 892, 88, 170, 18, 9, faint);
        if (Ui.showLyrics(x)) {
            box(c, 784, 166, 400, 26, 13, Ui.TEXT);
            box(c, 784, 214, 320, 26, 13, faint);
            box(c, 784, 262, 360, 26, 13, faint);
        }
        for (int i = 0; i < 3; i++) box(c, 896 + i * 92, 372, 44, 44, 22, i == 1 ? Ui.TEXT : faint);

        box(c, 128, 464, 432, 244, 32, card);
        Calendar t = Calendar.getInstance();
        int h = t.get(Calendar.HOUR_OF_DAY), m = t.get(Calendar.MINUTE);
        boolean h24 = Ui.clock24(x);
        String s = (h24 ? h : h % 12 == 0 ? 12 : h % 12) + (m < 10 ? ":0" : ":") + m;
        text(c, s, 96, 160, 600, Ui.TEXT);
        if (!h24) text(c, h < 12 ? "AM" : "PM", 38, 440, 600, Ui.TEXT2);

        box(c, 572, 464, 520, 244, 32, card);
        for (int i = 0; i < 3; i++) box(c, 604 + i * 164, 528, 116, 116, 28, faint);
        box(c, 1104, 464, 76, 244, 32, card);
        box(c, 1192, 464, 76, 244, 32, card);
    }

    private void line(float x1, float y1, float x2, float y2) {
        path.moveTo((x1 + dx) * k, y1 * k);
        path.lineTo((x2 + dx) * k, y2 * k);
    }

    /** Datar: jalan dilihat lurus dari atas. 3D: jalan menyempit ke depan. */
    private void map(Canvas c, Context x, int road) {
        boolean flat = Ui.MAP_FLAT.equals(Ui.mapPref(x)) || Ui.AUTO.equals(Ui.mapPref(x)) && Health.glTested(x) && Health.glMs(x) > Health.GL_OK;
        path.reset();
        if (flat) {
            line(128, 240, 748, 240);
            line(480, 12, 480, 452);
            line(650, 12, 650, 452);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(22 * k);
        } else {
            path.moveTo((400 + dx) * k, 452 * k);
            path.lineTo((560 + dx) * k, 452 * k);
            path.lineTo((490 + dx) * k, 120 * k);
            path.lineTo((470 + dx) * k, 120 * k);
            path.close();
            p.setStyle(Paint.Style.FILL);
        }
        p.setColor(road);
        c.drawPath(path, p);
        path.reset();
        path.moveTo((480 + dx) * k, 300 * k);
        path.lineTo((512 + dx) * k, 376 * k);
        path.lineTo((480 + dx) * k, 358 * k);
        path.lineTo((448 + dx) * k, 376 * k);
        path.close();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.TEXT);
        c.drawPath(path, p);
    }
}
