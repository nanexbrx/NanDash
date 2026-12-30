package com.goldendash.launcher;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tautan yang dibagikan Spotify → URI ("spotify:playlist:..."), dan nama playlist-nya. Tanpa kelas Android selain org.json. */
final class SpotifyLink {
    private static final Pattern WEB = Pattern.compile(
            "https?://open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(playlist|album|artist|track)/([A-Za-z0-9]{22})(?![A-Za-z0-9])");
    private static final Pattern URI = Pattern.compile("spotify:(playlist|album|artist|track):([A-Za-z0-9]{22})(?![A-Za-z0-9])");
    private static final Pattern SHORT = Pattern.compile("https://spotify\\.link/[A-Za-z0-9]+");

    private SpotifyLink() { }

    /** null = tidak ada tautan Spotify di teks ini. */
    static String parse(String text) {
        if (text == null) return null;
        for (Pattern p : new Pattern[] {WEB, URI}) {
            Matcher m = p.matcher(text);
            if (m.find()) return "spotify:" + m.group(1) + ":" + m.group(2);
        }
        return null;
    }

    /** Seperti parse, tetapi tautan pendek spotify.link ikut dibuka (perlu internet; jangan di thread utama). */
    static String resolve(String text) throws IOException {
        String uri = parse(text);
        if (uri != null || text == null) return uri;
        Matcher m = SHORT.matcher(text);
        if (!m.find()) return null;
        HttpURLConnection con = open(m.group());
        con.setInstanceFollowRedirects(false);
        try {
            return parse(con.getHeaderField("Location"));
        } finally {
            con.disconnect();
        }
    }

    /** Nama playlist dari Spotify; null bila tidak bisa diambil. Perlu internet. */
    static String title(String uri) {
        String[] p = uri.split(":");
        if (p.length != 3) return null;
        try {
            HttpURLConnection con = open("https://open.spotify.com/oembed?url="
                    + URLEncoder.encode("https://open.spotify.com/" + p[1] + "/" + p[2], "UTF-8"));
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                String t = new JSONObject(out.toString("UTF-8")).optString("title", "").trim();
                return t.isEmpty() ? null : t;
            } finally {
                con.disconnect();
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(8_000);
        con.setReadTimeout(8_000);
        return con;
    }
}
