package com.goldendash.launcher;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Pilihan berjajar dalam satu alur gelap; penanda perak meluncur ke yang aktif. */
final class Segments extends FrameLayout {
    static final float H = 84;
    private static final float PAD = 4;

    interface Pick {
        void pick(int i);
    }

    private final TextView[] items;
    private final Thumb thumb;
    private final float itemW;

    Segments(Context c, float itemW, String[] labels, Pick p) {
        super(c);
        this.itemW = itemW;
        setBackground(Ui.round(Ui.GROOVE, 22));
        thumb = Ui.add(this, new Thumb(c, false, Ui.picked(18)), PAD, PAD, itemW, H - 2 * PAD);
        items = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = Ui.add(this, Ui.text(c, 24, Ui.medium, Ui.TEXT2), PAD + i * itemW, PAD, itemW, H - 2 * PAD);
            t.setGravity(Gravity.CENTER);
            t.setText(labels[i]);
            Ui.pressable(t, 18);
            t.setOnClickListener(v -> p.pick(k));
            items[i] = t;
        }
    }

    static float width(float itemW, int n) {
        return itemW * n + 2 * PAD;
    }

    void choose(int on) {
        for (int i = 0; i < items.length; i++) {
            items[i].setTextColor(i == on ? Ui.ON_ACCENT : Ui.TEXT2);
            items[i].setSelected(i == on);
        }
        thumb.go(Ui.pxf(on * itemW));
    }
}
