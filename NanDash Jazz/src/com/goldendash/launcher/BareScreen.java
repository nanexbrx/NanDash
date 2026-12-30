package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Layar darurat bila tampilan biasa berulang kali gagal: nama aplikasi yang bisa dibuka dan dua tombol. Sengaja hanya
 * memakai komponen Android paling dasar, tanpa gambar dan tanpa kode kartu.
 */
final class BareScreen extends LinearLayout implements Apps.Listener {
    private final BaseAdapter adapter;

    BareScreen(final HomeActivity a) {
        super(a);
        setOrientation(VERTICAL);
        setBackgroundColor(0xFF17181A);
        int p = dp(16);
        setPadding(p, p, p, p);
        LinearLayout bar = new LinearLayout(a);
        TextView t = label(a, "Safe screen", 24);
        bar.addView(t, new LayoutParams(0, dp(80), 1));
        bar.addView(button(a, "Android settings", v -> Ui.start(a, new Intent(Settings.ACTION_SETTINGS))), new LayoutParams(dp(220), dp(80)));
        bar.addView(button(a, "Try normal view", v -> {
            Health.reset(a);
            a.recreate();
        }), new LayoutParams(dp(260), dp(80)));
        addView(bar);

        GridView g = new GridView(a);
        g.setNumColumns(4);
        adapter = new BaseAdapter() {
            @Override public int getCount() {
                return Apps.get(a).all().size();
            }

            @Override public Object getItem(int i) {
                return Apps.get(a).all().get(i);
            }

            @Override public long getItemId(int i) {
                return i;
            }

            @Override public View getView(int i, View v, ViewGroup parent) {
                TextView x = v instanceof TextView ? (TextView) v : label(a, "", 20);
                x.setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(76)));
                x.setText(Apps.get(a).all().get(i).label);
                return x;
            }
        };
        g.setAdapter(adapter);
        g.setOnItemClickListener((l, v, i, id) -> Apps.get(a).launch(a, Apps.get(a).all().get(i)));
        addView(g, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView label(Context c, String s, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private TextView button(Context c, String s, OnClickListener l) {
        TextView t = label(c, s, 20);
        t.setGravity(Gravity.CENTER);
        t.setBackgroundColor(0xFF34373D);
        t.setOnClickListener(l);
        return t;
    }

    @Override public void onAppsChanged() {
        adapter.notifyDataSetChanged();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Apps.get(getContext()).add(this);
        adapter.notifyDataSetChanged();
    }

    @Override protected void onDetachedFromWindow() {
        Apps.get(getContext()).remove(this);
        super.onDetachedFromWindow();
    }
}
