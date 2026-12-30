package com.goldendash.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Enam pintasan. Tekan lama untuk mengganti; hanya slot kosong pertama yang menampilkan "Tambah". */
final class ShortcutsCard extends FrameLayout implements Apps.Listener, SharedPreferences.OnSharedPreferenceChangeListener {
    private final FrameLayout[] cells = new FrameLayout[Shortcuts.N];
    private final ImageView[] icons = new ImageView[Shortcuts.N];
    private final TextView[] labels = new TextView[Shortcuts.N];

    ShortcutsCard(Context c) {
        super(c);
        setBackground(Ui.card());
        for (int i = 0; i < Shortcuts.N; i++) {
            final int slot = i;
            FrameLayout cell = Ui.add(this, new FrameLayout(c), 10 + (i % 3) * 167, 7 + (i / 3) * 116, 165, 114);
            icons[i] = Ui.add(cell, new ImageView(c), 44, 2, 76, 76);
            icons[i].setScaleType(ImageView.ScaleType.FIT_CENTER);
            labels[i] = Ui.add(cell, Ui.text(c, 24, Ui.medium, Ui.TEXT2), 2, 80, 161, 33);
            labels[i].setLetterSpacing(-0.03f);
            labels[i].setGravity(Gravity.CENTER_HORIZONTAL);
            Ui.pressable(cell, 22);
            cell.setOnClickListener(v -> tap(slot));
            cell.setOnLongClickListener(v -> {
                pick(slot);
                return true;
            });
            cells[i] = cell;
        }
        refresh();
    }

    private void tap(int slot) {
        Apps.App a = Shortcuts.get(getContext(), slot);
        if (a == null) pick(slot);
        else Apps.get(getContext()).launch(getContext(), a);
    }

    private void pick(final int slot) {
        final Context c = getContext();
        AppPicker.show(c, "Shortcut " + (slot + 1), true, a -> Shortcuts.set(c, slot, a));
    }

    private void refresh() {
        boolean offered = false;
        for (int i = 0; i < Shortcuts.N; i++) {
            Apps.App a = Shortcuts.get(getContext(), i);
            ImageView iv = icons[i];
            if (a != null) {
                iv.setImageTintList(null);
                iv.setImageBitmap(a.icon);
                iv.setBackground(null);
                iv.setPadding(0, 0, 0, 0);
                labels[i].setText(a.label);
                cells[i].setVisibility(VISIBLE);
            } else {
                iv.setImageResource(R.drawable.ic_add);
                iv.setImageTintList(ColorStateList.valueOf(Ui.TEXT2));
                iv.setBackground(Ui.round(Ui.CHIP, 16));
                int pad = Ui.px(15);
                iv.setPadding(pad, pad, pad, pad);
                labels[i].setText("Add");
                cells[i].setVisibility(offered ? INVISIBLE : VISIBLE);
                offered = true;
            }
        }
    }

    @Override public void onAppsChanged() {
        refresh();
    }

    @Override public void onSharedPreferenceChanged(SharedPreferences p, String key) {
        refresh();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Apps.get(getContext()).add(this);
        Shortcuts.prefs(getContext()).registerOnSharedPreferenceChangeListener(this);
        refresh();
    }

    @Override protected void onDetachedFromWindow() {
        Apps.get(getContext()).remove(this);
        Shortcuts.prefs(getContext()).unregisterOnSharedPreferenceChangeListener(this);
        super.onDetachedFromWindow();
    }
}
