package com.goldendash.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Cuaca sekarang dari Open-Meteo (gratis, tanpa API key) dan nama kota dari Geocoder. Diperbarui paling sering tiap
 * 30 menit atau saat pindah lebih dari 10 km; hasil terakhir disimpan supaya langsung tampil setelah headunit menyala.
 */
final class Weather {
    static final int NONE = -1, SUN = 0, PARTLY = 1, CLOUD = 2, FOG = 3, RAIN = 4, STORM = 5, SNOW = 6;
    static final int NO_TEMP = Integer.MIN_VALUE;

    static String city;
    static int temp = NO_TEMP;
    static int code = -1;
    static boolean day = true;

    /** Hasil pengamatan terakhir; {@link #temp} dan {@link #code} bisa berasal dari prakiraan bila ini sudah lama. */
    private static int seenTemp = NO_TEMP, seenCode = -1;
    private static boolean seenDay = true;
    private static Forecast hours;
    private static long at, lastTry;
    private static double lat = Double.NaN, lon = Double.NaN;
    private static boolean busy, loaded;

    private Weather() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    static void load(Context c) {
        if (loaded) return;
        loaded = true;
        SharedPreferences p = prefs(c);
        city = p.getString("city", null);
        seenTemp = p.getInt("temp", NO_TEMP);
        seenCode = p.getInt("code", -1);
        seenDay = p.getBoolean("day", true);
        hours = Forecast.load(p.getString("hours", null));
        at = p.getLong("at", 0);
        lat = Double.longBitsToDouble(p.getLong("lat", Double.doubleToLongBits(Double.NaN)));
        lon = Double.longBitsToDouble(p.getLong("lon", Double.doubleToLongBits(Double.NaN)));
        sync();
    }

    /** Pilih yang ditampilkan: pengamatan bila masih baru, lalu prakiraan jam ini, lalu kosong. */
    static void sync() {
        long now = System.currentTimeMillis();
        int i = hours == null ? -1 : hours.index(now / 1000);
        if (at > 0 && Math.abs(now - at) < 90 * 60_000L || i < 0 && at > 0 && Math.abs(now - at) < 3 * 3600_000L) {
            temp = seenTemp;
            code = seenCode;
            day = seenDay;
        } else if (i >= 0) {
            temp = hours.temp[i];
            code = hours.code[i];
            int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            day = h >= 6 && h < 18;
        } else {
            temp = NO_TEMP;
            code = -1;
        }
    }

    /** Satu keterangan paling berguna: hujan mulai atau reda jam berapa; kosong bila tidak ada. */
    static String rainHint(Context c) {
        if (hours != null) {
            int k = kind();
            long[] h = hours.rainHint(System.currentTimeMillis() / 1000, k == RAIN || k == STORM);
            if (h[0] == Forecast.RAIN_AT) return "Rain at " + Clock.hour(c, new Date(h[1] * 1000));
            if (h[0] == Forecast.RAIN_UNTIL) return "Rain until " + Clock.hour(c, new Date(h[1] * 1000));
        }
        return "";
    }

    static void update(Context c, Location l, final Runnable done) {
        load(c);
        if (busy || l == null) return;
        long now = System.currentTimeMillis();
        final boolean moved = Double.isNaN(lat) || distance(l) > 10_000;
        boolean fresh = at > 0 && at <= now && now - at < 30 * 60_000L;
        if (!moved && fresh) return;
        // Batasi percobaan: 5 menit bila tidak pindah (mis. sedang tanpa internet), 1 menit bila sudah pindah kota.
        long gap = moved ? 60_000L : 5 * 60_000L;
        if (lastTry > 0 && Math.abs(now - lastTry) < gap) return;
        lastTry = now;
        busy = true;
        final Context app = c.getApplicationContext();
        final double la = l.getLatitude(), lo = l.getLongitude();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            final String name = geocode(app, la, lo);
            int t = NO_TEMP, cd = -1;
            boolean d = true, ok = false;
            Forecast f = null;
            try {
                String url = String.format(Locale.US, "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f"
                        + "&current=temperature_2m,weather_code,is_day"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability&forecast_days=3"
                        + "&timeformat=unixtime&timezone=auto", la, lo);
                JSONObject all = new JSONObject(get(url)), cur = all.getJSONObject("current");
                t = (int) Math.round(cur.getDouble("temperature_2m"));
                cd = cur.getInt("weather_code");
                d = cur.optInt("is_day", 1) == 1;
                ok = true;
                f = hourly(all.getJSONObject("hourly"));
            } catch (Exception ignored) { }
            final int ft = t, fc = cd;
            final boolean fd = d, fok = ok;
            final Forecast ff = f;
            main.post(() -> {
                busy = false;
                // Nama kota lama tidak boleh menempel di cuaca lokasi baru.
                if (name != null) city = name;
                else if (moved && fok) city = null;
                if (fok) {
                    seenTemp = ft;
                    seenCode = fc;
                    seenDay = fd;
                    if (ff != null) hours = ff;
                    at = System.currentTimeMillis();
                    lat = la;
                    lon = lo;
                }
                sync();
                prefs(app).edit().putString("city", city).putInt("temp", seenTemp).putInt("code", seenCode)
                        .putString("hours", hours == null ? null : hours.save()).putBoolean("day", seenDay).putLong("at", at)
                        .putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).apply();
                done.run();
            });
        }, "weather").start();
    }

    private static Forecast hourly(JSONObject h) throws org.json.JSONException {
        JSONArray tm = h.getJSONArray("time"), t = h.getJSONArray("temperature_2m");
        JSONArray c = h.getJSONArray("weather_code"), p = h.getJSONArray("precipitation_probability");
        int n = tm.length();
        if (n == 0) return null;
        int[] tt = new int[n], cc = new int[n], pp = new int[n];
        for (int i = 0; i < n; i++) {
            tt[i] = (int) Math.round(t.optDouble(i, 0));
            cc[i] = c.optInt(i, 0);
            pp[i] = p.optInt(i, 0);
        }
        return new Forecast(tm.getLong(0), tt, cc, pp);
    }

    private static float distance(Location l) {
        float[] r = new float[1];
        Location.distanceBetween(lat, lon, l.getLatitude(), l.getLongitude(), r);
        return r[0];
    }

    private static String geocode(Context c, double la, double lo) {
        if (!Geocoder.isPresent()) return null;
        try {
            List<Address> list = new Geocoder(c, new Locale("id", "ID")).getFromLocation(la, lo, 1);
            if (list == null || list.isEmpty()) return null;
            Address a = list.get(0);
            String n = a.getLocality();
            if (TextUtils.isEmpty(n)) n = a.getSubAdminArea();
            if (TextUtils.isEmpty(n)) n = a.getAdminArea();
            if (TextUtils.isEmpty(n)) return null;
            return n.replaceFirst("^(Kota|Kabupaten|Kab\\.|Kecamatan)\\s+", "");
        } catch (Exception e) {
            return null;
        }
    }

    private static String get(String url) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10_000);
        con.setReadTimeout(10_000);
        try (InputStream in = con.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } finally {
            con.disconnect();
        }
    }

    /** Kode cuaca WMO → bentuk ikon. */
    static int kind() {
        int c = code;
        if (c < 0) return NONE;
        if (c <= 1) return SUN;
        if (c == 2) return PARTLY;
        if (c == 3) return CLOUD;
        if (c == 45 || c == 48) return FOG;
        if ((c >= 71 && c <= 77) || c == 85 || c == 86) return SNOW;
        if (c >= 95) return STORM;
        if (c >= 51) return RAIN;
        return CLOUD;
    }

    static String desc() {
        int c = code;
        if (c < 0) return null;
        if (c == 0) return "Clear";
        if (c == 1) return "Clear";
        if (c == 2) return "Partly cloudy";
        if (c == 3) return "Cloudy";
        if (c == 45 || c == 48) return "Foggy";
        if (c >= 51 && c <= 57) return "Drizzle";
        if (c == 61 || c == 80) return "Light rain";
        if (c == 63 || c == 81) return "Rain";
        if (c == 65 || c == 82) return "Heavy rain";
        if (c == 66 || c == 67) return "Rain";
        if ((c >= 71 && c <= 77) || c == 85 || c == 86) return "Snow";
        if (c >= 95) return "Thunderstorm";
        return "Cloudy";
    }
}
