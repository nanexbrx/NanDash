package com.goldendash.launcher;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lirik sinkron dari LRCLIB (gratis, tanpa API key) dan pembaca format LRC. Tanpa kelas Android selain org.json. */
final class LrcLib {
    private static final String API = "https://lrclib.net/api/";
    private static final String AGENT = "GoldenDash/0.5.0 (Android car launcher)";
    /** Beda durasi terbesar (detik) supaya lirik versi live/remix tidak terpasang ke lagu ini. */
    static final double MAX_DIFF = 3;
    /** Kecocokan bunyi terkecil untuk versi Latin. */
    static final double MIN_MATCH = 0.5;

    private static final Pattern TAG = Pattern.compile("\\G\\s*\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

    /** Server minta menunggu (429/503). */
    static final class Busy extends IOException {
        final long waitMs;

        Busy(long waitMs) {
            super("LRCLIB sibuk");
            this.waitMs = waitMs;
        }
    }

    /** Baris lirik, urut waktu. */
    static final class Lines {
        final long[] at;
        final String[] text;

        private Lines(long[] at, String[] text) {
            this.at = at;
            this.text = text;
        }

        /** Waktu yang sama dengan teks lain. */
        Lines with(String[] other) {
            return new Lines(at, other);
        }

        /** Baris yang sedang dinyanyikan; -1 = belum mulai. */
        int index(long ms) {
            int lo = 0, hi = at.length;
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (at[mid] <= ms) lo = mid + 1;
                else hi = mid;
            }
            return lo - 1;
        }
    }

    private LrcLib() { }

    /** null = tidak ada baris berwaktu. */
    static Lines parse(String lrc) {
        if (lrc == null) return null;
        List<Object[]> rows = new ArrayList<>();
        for (String line : lrc.split("\\r?\\n")) {
            List<Long> times = new ArrayList<>();
            Matcher m = TAG.matcher(line);
            int end = 0;
            while (m.find()) {
                String f = m.group(3);
                long ms = f == null ? 0 : Long.parseLong((f + "00").substring(0, 3));
                times.add(Long.parseLong(m.group(1)) * 60_000 + Long.parseLong(m.group(2)) * 1000 + ms);
                end = m.end();
            }
            String text = WORD_TAG.matcher(line.substring(end)).replaceAll("").trim();
            for (Long t : times) rows.add(new Object[] {t, text});
        }
        if (rows.isEmpty()) return null;
        Collections.sort(rows, (a, b) -> Long.compare((Long) a[0], (Long) b[0]));
        long[] at = new long[rows.size()];
        String[] text = new String[at.length];
        for (int i = 0; i < at.length; i++) {
            at[i] = (Long) rows.get(i)[0];
            text[i] = (String) rows.get(i)[1];
        }
        return new Lines(at, text);
    }

    /** Judul tanpa tambahan "(feat. ...)" atau " - Remastered 2011" yang sering beda antara Spotify dan LRCLIB. */
    static String cleanTitle(String t) {
        String s = t.replaceAll("(?i)\\s*[(\\[](feat|ft|with|from)\\b[^)\\]]*[)\\]]", "")
                .replaceAll("(?i)\\s+-\\s+[^-]*\\b(remaster(ed)?|version|edit|mix|from)\\b.*$", "").trim();
        return s.isEmpty() ? t : s;
    }

    static String firstArtist(String a) {
        String s = a.split("\\s*[,;&]\\s*|(?i)\\s+(feat|ft)\\.?\\s+")[0].trim();
        return s.isEmpty() ? a : s;
    }

    /** Teks LRC, atau null bila LRCLIB tidak punya lirik sinkronnya. IOException = coba lagi nanti. */
    static String fetch(String title, String artist, long durationMs) throws IOException {
        try {
            String one = get("get?track_name=" + enc(title) + "&artist_name=" + enc(artist)
                    + "&duration=" + Math.round(durationMs / 1000.0));
            String lrc = one == null ? null : synced(new JSONObject(one));
            if (lrc != null) return lrc;
            String many = get("search?track_name=" + enc(cleanTitle(title)) + "&artist_name=" + enc(firstArtist(artist)));
            if (many == null) return null;
            JSONArray list = new JSONArray(many);
            double best = MAX_DIFF;
            for (int i = 0; i < list.length(); i++) {
                JSONObject o = list.getJSONObject(i);
                String s = synced(o);
                double diff = Math.abs(o.optDouble("duration", 0) - durationMs / 1000.0);
                if (s == null || diff > best || (lrc != null && diff == best)) continue;
                best = diff;
                lrc = s;
            }
            return lrc;
        } catch (JSONException e) {
            // Mis. halaman login WiFi, bukan jawaban LRCLIB.
            throw new IOException(e);
        }
    }

    /**
     * Versi huruf Latin dari lirik yang sama (romaji, pinyin, dan sejenisnya) yang ditulis orang, atau null bila tidak
     * ada. Terjemahan ditolak dengan membandingkan bunyinya.
     */
    static String fetchLatin(String title, String artist, long durationMs, Lines original) throws IOException {
        String many = get("search?track_name=" + enc(cleanTitle(title)) + "&artist_name=" + enc(firstArtist(artist)));
        if (many == null) return null;
        try {
            return pickLatin(new JSONArray(many), durationMs, original);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    static String pickLatin(JSONArray list, long durationMs, Lines original) throws JSONException {
        String out = null;
        double best = MIN_MATCH;
        for (int i = 0; i < list.length(); i++) {
            JSONObject o = list.getJSONObject(i);
            String s = synced(o);
            if (s == null || Math.abs(o.optDouble("duration", 0) - durationMs / 1000.0) > MAX_DIFF) continue;
            double m = Latin.match(original, parse(s));
            if (m <= best) continue;
            best = m;
            out = s;
        }
        return out;
    }

    private static String synced(JSONObject o) {
        if (o.isNull("syncedLyrics")) return null;
        String s = o.optString("syncedLyrics", "");
        return parse(s) == null ? null : s;
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8");
    }

    /** null = 404/400 (tidak ada). */
    private static String get(String path) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(API + path).openConnection();
        con.setConnectTimeout(10_000);
        con.setReadTimeout(15_000);
        con.setRequestProperty("User-Agent", AGENT);
        try {
            int code = con.getResponseCode();
            if (code == 404 || code == 400) return null;
            if (code == 429 || code == 503) {
                long sec = 60;
                try {
                    sec = Long.parseLong(con.getHeaderField("Retry-After"));
                } catch (NumberFormatException ignored) { }
                throw new Busy(Math.max(1, Math.min(sec, 3600)) * 1300);
            }
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                return out.toString("UTF-8");
            }
        } finally {
            con.disconnect();
        }
    }
}
