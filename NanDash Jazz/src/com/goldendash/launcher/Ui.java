package com.goldendash.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/**
 * Satuan, warna, dan pembuat view bersama. Semua posisi ditulis dalam satuan desain 1280×720 (layar NWD K2401) lalu
 * diskalakan ke layar sebenarnya, jadi tata letaknya mengikuti mockup di layar mana pun.
 *
 * Warna adalah token tema (Terang/Gelap, lihat {@link #theme}). View membaca token saat dibuat, jadi ganti tema =
 * bangun ulang tampilan (HomeActivity.applyTheme).
 */
final class Ui {
    static final float W = 1280f, H = 720f;
    static final int WHITE = 0xFFFFFFFF;

    static final String LIGHT = "light", DARK = "dark", AUTO = "auto";

    static boolean dark;
    static int TEXT, TEXT2, TEXT3, ACCENT, ACCENT_LIGHT, ON_ACCENT, TRACK, OFF, LINE, RIPPLE;
    /** Kartu (atas/bawah), kotak di atas peta, tombol sekunder, jalur geseran, awan dan matahari, warna jendela. */
    static int CARD_T, CARD_B, OVER, CHIP, SLOT, CLOUD, SUN, WINDOW;
    /** Kelompok baris di dalam kartu, dan alur tempat pilihan berjajar. */
    static int GROUP, GROOVE;
    /** Bar kaca: tujuan yang aktif dan yang tidak, sama dengan NanDash Connect. */
    static int BAR_ON, BAR_OFF;
    /** Tepi krom kartu, dari kiri atas ke kanan bawah. */
    static int[] RIM;
    /** Tepi kartu lagu, yang tetap gelap di kedua tema. */
    static final int[] DOCK_RIM = {0x52F4F6F8, 0x2480868E, 0x12FFFFFF, 0x33C5CAD0};
    static int DIALOG;

    static float s = 1f;
    static Typeface regular = Typeface.DEFAULT, medium = Typeface.DEFAULT, bold = Typeface.DEFAULT_BOLD;

    static {
        theme(false);
    }

    private Ui() { }

    static void theme(boolean d) {
        dark = d;
        TRACK = 0x33FFFFFF;
        ACCENT_LIGHT = 0xFFECEEF0;
        ACCENT = 0xFFA3A8AF;
        ON_ACCENT = 0xFF1A1B1E;
        if (d) {
            // Malam: satin hitam dengan tepi krom.
            TEXT = 0xFFF1F1EF;
            TEXT2 = 0xFFC3C6CB;
            TEXT3 = 0xFF9A9EA5;
            OFF = 0x66FFFFFF;
            LINE = 0x26FFFFFF;
            RIPPLE = 0x33FFFFFF;
            CARD_T = 0xF02C2E33;
            CARD_B = 0xF5101114;
            OVER = 0xF01B1C1F;
            CHIP = 0x21FFFFFF;
            SLOT = 0x99303237;
            CLOUD = 0xFFCFD5DC;
            SUN = 0xFFE3BD62;
            WINDOW = 0xFF17181A;
            GROUP = 0x12FFFFFF;
            GROOVE = 0x47000000;
            BAR_ON = 0xFFB3B6FF;
            BAR_OFF = 0xFFD0D3D8;
            RIM = new int[] {0x52EEF1F4, 0x2480868E, 0x12FFFFFF, 0x33C5CAD0};
            DIALOG = android.R.style.Theme_DeviceDefault_Dialog_Alert;
        } else {
            // Siang: perak redup, sengaja tidak putih supaya tidak silau saat mendung.
            TEXT = 0xFF131416;
            TEXT2 = 0xFF33363B;
            TEXT3 = 0xFF565B62;
            OFF = 0x66000000;
            LINE = 0x26000000;
            RIPPLE = 0x26000000;
            CARD_T = 0xFFCDD0D5;
            CARD_B = 0xFFB8BCC3;
            OVER = 0xF2C6C9CE;
            CHIP = 0x1F141416;
            SLOT = 0x993A3C41;
            CLOUD = 0xFF5D6876;
            SUN = 0xFFA86A00;
            WINDOW = 0xFFA2A4A8;
            GROUP = 0x12141416;
            GROOVE = 0x21141416;
            BAR_ON = 0xFF2B2A5A;
            BAR_OFF = 0xFF2F3237;
            RIM = new int[] {0x99ECEEF0, 0x408F959D, 0x33FFFFFF, 0x668A9099};
            DIALOG = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
        }
    }

    static String themePref(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("theme", AUTO);
    }

    static void setThemePref(Context c, String t) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("theme", t).apply();
    }

    /** Sidebar di kanan layar (untuk mobil yang headunit-nya lebih dekat ke tangan kanan pengemudi). */
    static boolean sidebarRight(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("sidebarRight", false);
    }

    static void setSidebarRight(Context c, boolean right) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("sidebarRight", right).apply();
    }

    /** Speedometer di kartu kanan atas; bila disembunyikan, peta melebar memenuhi kartu. */
    static boolean showSpeed(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("showSpeed", true);
    }

    static void setShowSpeed(Context c, boolean show) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("showSpeed", show).apply();
    }

    static boolean showLyrics(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("showLyrics", true);
    }

    static void setShowLyrics(Context c, boolean show) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("showLyrics", show).apply();
    }

    static boolean intro(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("intro", true);
    }

    static boolean introSound(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("introSound", true);
    }

    static void setIntroSound(Context c, boolean on) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("introSound", on).apply();
    }

    static void setIntro(Context c, boolean on) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("intro", on).apply();
    }

    static boolean clock24(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("clock24", false);
    }

    static void setClock24(Context c, boolean on) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("clock24", on).apply();
    }

    /** Peta di home: AUTO = 3D bila lolos tes kelancaran, MAP_3D = paksa 3D, MAP_FLAT = selalu datar. */
    static final String MAP_3D = "3d", MAP_FLAT = "flat";

    static String mapPref(Context c) {
        return c.getSharedPreferences("ui", Context.MODE_PRIVATE).getString("map", AUTO);
    }

    static void setMapPref(Context c, String m) {
        c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putString("map", m).apply();
    }

    /** Tema yang seharusnya aktif sekarang; Otomatis = gelap pukul 18.00–06.00. */
    static boolean wantDark(Context c) {
        String t = themePref(c);
        if (AUTO.equals(t)) {
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            return h >= 18 || h < 6;
        }
        return DARK.equals(t);
    }

    static void init(int w, int h) {
        s = Math.min(w / W, h / H);
        regular = Typeface.create("sans-serif", Typeface.NORMAL);
        medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        bold = Typeface.create("sans-serif", Typeface.BOLD);
    }

    static int px(float u) {
        return Math.round(u * s);
    }

    static float pxf(float u) {
        return u * s;
    }

    static FrameLayout.LayoutParams at(float x, float y, float w, float h) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.max(1, px(w)), Math.max(1, px(h)));
        lp.leftMargin = px(x);
        lp.topMargin = px(y);
        return lp;
    }

    static <T extends View> T add(ViewGroup parent, T v, float x, float y, float w, float h) {
        parent.addView(v, at(x, y, w, h));
        return v;
    }

    static TextView text(Context c, float size, Typeface tf, int color) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(size));
        t.setTypeface(tf);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    static ImageView icon(Context c, int res, int tint) {
        ImageView iv = new ImageView(c);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(res);
        if (tint != 0) iv.setImageTintList(ColorStateList.valueOf(tint));
        return iv;
    }

    static Drawable card() {
        return new Panel(32, CARD_T, CARD_B, RIM);
    }

    /** Kotak yang menumpang di atas peta. */
    static Drawable over(float radius) {
        return dark ? new Panel(radius, 0xE0363940, 0xE01B1C1F, RIM) : new Panel(radius, 0xEBD6D8DC, 0xEBC0C3C9, RIM);
    }

    /** Tombol sekunder dan kolom cari. */
    static Drawable field(float radius) {
        return round(CHIP, radius);
    }

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        shape(g, radius);
        return g;
    }

    /** Tombol utama dan pilihan aktif: perak satin, teksnya {@link #ON_ACCENT}. radius < 0 = lingkaran. */
    static Drawable accent(float radius) {
        return new Panel(radius, ACCENT_LIGHT, ACCENT, null);
    }

    /** Pilihan aktif di dalam alur; di tema terang tetap lebih terang dari kartunya. */
    static Drawable picked(float radius) {
        return new Panel(radius, ACCENT_LIGHT, dark ? ACCENT : 0xFFD5D8DC, null);
    }

    private static void shape(GradientDrawable g, float radius) {
        if (radius < 0) g.setShape(GradientDrawable.OVAL);
        else g.setCornerRadius(pxf(radius));
    }

    /** Efek tekan (ripple) di atas isi view. */
    static void pressable(View v, float radius) {
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(RIPPLE), null, round(WHITE, radius)));
        v.setClickable(true);
        Motion.squash(v);
    }

    /** Potong isi view menjadi persegi bersudut bulat. */
    static void clip(View v, final float radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), pxf(radius));
            }
        });
        v.setClipToOutline(true);
    }

    static boolean start(Context c, Intent i) {
        try {
            if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (RuntimeException e) {
            Toast.makeText(c, "Cannot be opened on this head unit", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    static String mmss(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s >= 3600) return (s / 3600) + ":" + (s / 60 % 60 < 10 ? "0" : "") + (s / 60 % 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
