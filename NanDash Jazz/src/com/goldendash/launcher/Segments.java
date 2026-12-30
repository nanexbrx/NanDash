package com.goldendash.launcher;

import android.content.Context;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Pilihan berjajar dalam satu alur gelap; hanya yang aktif berwarna perak. */
final class Segments extends FrameLayout {
    static final float H = 84;
    private static final float PAD = 4;

    interface Pick {
        void pick(int i);
    }

    private final TextView[] items;

    Segments(Context c, float itemW, String[] labels, Pick p) {
        super(c);
        setBackground(Ui.round(Ui.GROOVE, 22));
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
            items[i].setBackground(i == on ? Ui.picked(18) : null);
            items[i].setTextColor(i == on ? Ui.ON_ACCENT : Ui.TEXT2);
            items[i].setSelected(i == on);
        }
    }
}
