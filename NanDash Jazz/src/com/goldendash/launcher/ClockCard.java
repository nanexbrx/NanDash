package com.goldendash.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.Date;

/** Sapaan, jam besar dengan cuaca di sampingnya, lalu tanggal dan keadaan cuaca. Tanpa data cuaca, jamnya melebar. */
final class ClockCard extends FrameLayout implements Loc.Listener {
    private final TextView greet, date, temp, cond;
    private final RollText time;
    private final WeatherIcon icon;
    private boolean big;
    /** Lebar jam bila ada cuaca di sampingnya. */
    private static final float TIME_W = 292;

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Weather.sync();
            show();
        }
    };

    ClockCard(Context c) {
        super(c);
        setBackground(Ui.card());
        greet = Ui.add(this, Ui.text(c, 29, Ui.medium, Ui.TEXT2), 24, 18, 390, 40);
        time = Ui.add(this, new RollText(c), 21, 54, TIME_W, 116);
        time.setTypeface(Ui.bold);
        time.setTextColor(Ui.TEXT);
        time.setIncludeFontPadding(false);
        time.setSingleLine(true);
        time.setLetterSpacing(-0.04f);
        time.setGravity(Gravity.CENTER_VERTICAL);
        icon = Ui.add(this, new WeatherIcon(c), 324, 56, 84, 66);
        temp = Ui.add(this, Ui.text(c, 40, Ui.bold, Ui.TEXT), 316, 122, 104, 48);
        temp.setGravity(Gravity.CENTER);
        date = Ui.add(this, Ui.text(c, 26, Ui.medium, Ui.TEXT2), 24, 190, 244, 38);
        date.setGravity(Gravity.CENTER_VERTICAL);
        cond = Ui.add(this, Ui.text(c, 26, Ui.medium, Ui.TEXT2), 194, 190, 214, 38);
        cond.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        Weather.load(c);
        show();
    }

    private void show() {
        Context c = getContext();
        boolean has = Weather.temp != Weather.NO_TEMP;
        if (big == has) {
            big = !has;
            time.setLayoutParams(Ui.at(21, 54, big ? 390 : TIME_W, 116));
        }
        String said = Connect.get(c).message();
        Motion.text(greet, said.isEmpty() ? Clock.greeting() + ", " + c.getString(R.string.owner) + "!" : said);
        Date now = new Date();
        String t = Clock.time(c, now), half = Clock.half(c, now);
        SpannableString s = new SpannableString(half.isEmpty() ? t : t + " " + half);
        if (!half.isEmpty()) {
            s.setSpan(new RelativeSizeSpan(0.36f), t.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(Ui.TEXT2), t.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        time.roll(s, t.length());
        String rain = has ? Weather.rainHint(c) : "";
        date.setText(Clock.date(now, !rain.isEmpty()));
        date.setLayoutParams(Ui.at(24, 190, rain.isEmpty() ? 384 : 170, 38));
        fill(time, 112, big ? 384 : TIME_W - 4);
        int v = has ? View.VISIBLE : View.GONE;
        icon.setVisibility(v);
        temp.setVisibility(v);
        cond.setVisibility(v);
        if (!has) return;
        temp.setText(Weather.temp + "°");
        // Ikon sudah menunjukkan cuacanya; tulisan hanya untuk kabar yang berguna.
        cond.setText(rain);
        icon.invalidate();
    }

    /** Huruf sebesar mungkin sampai selebar kartu, supaya jam pendek ("1:02") tidak menyisakan ruang kosong. */
    private static void fill(TextView v, float max, float width) {
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 100);
        int any = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        v.measure(any, any);
        float w = Math.max(1, v.getMeasuredWidth());
        v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Math.min(Ui.pxf(max), 100 * Ui.pxf(width) / w * 0.99f));
    }

    @Override public void onLocation(Location l) {
        Weather.update(getContext(), l, this::show);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getContext().registerReceiver(tick, Clock.filter());
        Loc.get(getContext()).add(this);
        Connect.get(getContext()).onMessage(this::show);
        Weather.sync();
        show();
    }

    @Override protected void onDetachedFromWindow() {
        getContext().unregisterReceiver(tick);
        Loc.get(getContext()).remove(this);
        super.onDetachedFromWindow();
    }
}
