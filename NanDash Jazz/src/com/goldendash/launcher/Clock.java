package com.goldendash.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Format jam dan tanggal berbahasa Inggris, dan siaran yang menandai jam perlu digambar ulang. */
final class Clock {
    private static final Locale EN = Locale.US;

    private Clock() { }

    static String time(Context c, Date d) {
        return new SimpleDateFormat(Ui.clock24(c) ? "HH:mm" : "h:mm", EN).format(d);
    }

    /** "AM"/"PM", atau kosong di format 24 jam. */
    static String half(Context c, Date d) {
        return Ui.clock24(c) ? "" : new SimpleDateFormat("a", Locale.US).format(d).toUpperCase(Locale.US);
    }

    /** Jam bulat untuk perkiraan cuaca: "8 PM" atau "20:00". Spasi tak terputus supaya tidak pindah baris. */
    static String hour(Context c, Date d) {
        return Ui.clock24(c) ? new SimpleDateFormat("HH:mm", EN).format(d)
                : new SimpleDateFormat("h", Locale.US).format(d) + "\u00a0" + half(c, d);
    }

    static String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 4 && h < 11 ? "Good morning" : h >= 11 && h < 17 ? "Good afternoon" : h >= 17 && h < 21 ? "Good evening" : "Good night";
    }

    /** brief: "Wed, 30 Dec", supaya muat berdampingan dengan kabar hujan. */
    static String date(Date d, boolean brief) {
        return new SimpleDateFormat(brief ? "EEE, d MMM" : "EEEE, d MMMM", EN).format(d);
    }

    static IntentFilter filter() {
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        return f;
    }
}
