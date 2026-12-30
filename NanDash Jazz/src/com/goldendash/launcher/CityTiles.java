package com.goldendash.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Data peta untuk peta 3D: tile vektor OpenStreetMap dari OpenFreeMap (gratis, tanpa API key), dan mesh kota di
 * sekitar mobil. Tile disimpan di cache disk (diperbarui setelah 7 hari bila online, maks. ±40 MB), jadi daerah yang
 * pernah dilewati tetap ada saat offline. Semarang dan sekitarnya sudah ikut di dalam aplikasi (assets/city). Unduhan dan pembuatan mesh berjalan di dua thread latar terpisah, supaya
 * jaringan yang lambat tidak menahan peta yang datanya sudah ada.
 */
final class CityTiles {
    static final String ATTRIBUTION = "© OpenStreetMap, OpenMapTiles";

    interface Listener {
        void onCity(CityMesh m);
    }

    private static final String INDEX = "https://tiles.openfreemap.org/planet";
    private static final String AGENT = "GoldenDash (Android; map tiles)";
    private static final long MAX_AGE = 7L * 24 * 3600_000L, BUNDLED_AGE = 60L * 24 * 3600_000L, INDEX_AGE = 24 * 3600_000L, RETRY = 30_000L;
    private static final long DISK_MAX = 40L * 1024 * 1024;
    /** Mesh dibuat ulang setelah mobil sejauh ini dari pusatnya, meter. */
    private static final float MOVE = 75;
    private static final double REACH = 0.18;

    private static CityTiles instance;

    private final Context ctx;
    private final File dir;
    private final Handler main = new Handler(Looper.getMainLooper()), net, work;
    private final List<Listener> listeners = new ArrayList<>();
    /** Tile bawaan aplikasi, dan kapan aplikasinya dipasang (umur data bawaan dihitung dari situ). */
    private final Set<String> bundled = new HashSet<>();
    private long bundledAt;
    private final Set<Long> pending = new HashSet<>();
    private final Map<Long, Long> failed = new HashMap<>();
    /** Tile yang sudah dibaca; hanya disentuh dari thread {@link #work}. */
    private final LinkedHashMap<Long, Mvt> mem = new LinkedHashMap<Long, Mvt>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Mvt> e) {
            return size() > 5;
        }
    };
    private CityMesh mesh;
    private boolean building, dirty;
    private double lat = Double.NaN, lon;
    private float ahead;

    static CityTiles get(Context c) {
        if (instance == null) instance = new CityTiles(c.getApplicationContext());
        return instance;
    }

    private CityTiles(Context c) {
        ctx = c;
        dir = new File(c.getCacheDir(), "city");
        try {
            String[] names = c.getAssets().list("city");
            if (names != null) bundled.addAll(Arrays.asList(names));
            bundledAt = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (IOException | android.content.pm.PackageManager.NameNotFoundException e) {
            android.util.Log.w("GoldenDash", "peta bawaan", e);
        }
        net = thread("city-net");
        work = thread("city");
    }

    private static Handler thread(String name) {
        HandlerThread t = new HandlerThread(name, Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        return new Handler(t.getLooper());
    }

    void add(Listener l) {
        listeners.add(l);
        if (mesh != null) l.onCity(mesh);
    }

    void remove(Listener l) {
        listeners.remove(l);
    }

    CityMesh mesh() {
        return mesh;
    }

    /** Posisi mobil; {@code bearing} NaN bila belum diketahui. Aman dipanggil tiap fix GPS. */
    void near(double la, double lo, float bearing) {
        lat = la;
        lon = lo;
        ahead = bearing;
        request();
    }

    private void request() {
        if (Double.isNaN(lat) || Math.abs(lat) > 84) return;
        double x = CityMesh.tileX(lon), y = CityMesh.tileY(lat);
        for (int[] t : around(x, y)) want(t[0], t[1]);
        if (building) return;
        if (!dirty && mesh != null && Math.hypot(x - mesh.cx, y - mesh.cy) * mesh.scale < MOVE) return;
        building = true;
        dirty = false;
        // Pusat mesh digeser sedikit ke depan mobil, supaya tidak cepat kehabisan gedung di depan.
        final float scale = CityMesh.metersPerTile(lat);
        double r = Math.toRadians(ahead), push = Float.isNaN(ahead) ? 0 : 45 / scale;
        final double cx = x + Math.sin(r) * push, cy = y - Math.cos(r) * push;
        final List<int[]> tiles = around(x, y);
        work.post(() -> {
            CityMesh m = null;
            try {
                List<CityMesh.Tile> got = new ArrayList<>();
                for (int[] t : tiles) {
                    Mvt d = read(t[0], t[1]);
                    if (d != null) got.add(new CityMesh.Tile(t[0], t[1], d));
                }
                m = CityMesh.build(got, Double.isNaN(cx) ? x : cx, Double.isNaN(cy) ? y : cy, scale);
            } catch (RuntimeException | OutOfMemoryError e) {
                android.util.Log.w("GoldenDash", "mesh", e);
            }
            final CityMesh fm = m;
            main.post(() -> {
                building = false;
                if (fm == null) return;
                mesh = fm;
                for (Listener l : new ArrayList<>(listeners)) l.onCity(fm);
                if (dirty) request();
            });
        });
    }

    private static List<int[]> around(double x, double y) {
        List<int[]> out = new ArrayList<>();
        int n = 1 << CityMesh.ZOOM;
        for (int j = (int) Math.floor(y - REACH); j <= (int) Math.floor(y + REACH); j++) {
            for (int i = (int) Math.floor(x - REACH); i <= (int) Math.floor(x + REACH); i++) {
                if (j >= 0 && j < n) out.add(new int[] {((i % n) + n) % n, j});
            }
        }
        return out;
    }

    private static long id(int x, int y) {
        return ((long) x << 32) | y;
    }

    private File file(int x, int y) {
        return new File(dir, x + "_" + y + ".pbf");
    }

    /** Dari memori atau disk; dijalankan di thread {@link #work}. */
    private Mvt read(int x, int y) {
        Mvt m = mem.get(id(x, y));
        if (m != null) return m;
        File f = file(x, y);
        if (f.exists()) {
            try {
                m = Mvt.read(unzip(bytes(new FileInputStream(f))));
                // Unduhan yang ternyata kosong tidak boleh menutupi peta bawaan.
                if (m.roads.isEmpty() && bundled.contains(f.getName())) m = null;
            } catch (IOException | RuntimeException e) {
                // Berkas rusak: buang, nanti diunduh lagi.
                f.delete();
            }
        }
        if (m == null && bundled.contains(f.getName())) {
            try {
                m = Mvt.read(unzip(bytes(ctx.getAssets().open("city/" + f.getName()))));
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("GoldenDash", "peta bawaan " + f.getName(), e);
            }
        }
        if (m == null) return null;
        mem.put(id(x, y), m);
        return m;
    }

    private void want(final int x, final int y) {
        final long k = id(x, y);
        if (pending.contains(k)) return;
        File f = file(x, y);
        long now = System.currentTimeMillis();
        if (f.exists() ? Math.abs(now - f.lastModified()) < MAX_AGE
                : bundled.contains(f.getName()) && Math.abs(now - bundledAt) < BUNDLED_AGE) return;
        Long bad = failed.get(k);
        if (bad != null && Math.abs(System.currentTimeMillis() - bad) < RETRY || !online()) return;
        pending.add(k);
        net.post(() -> {
            boolean ok = false;
            try {
                byte[] b = download(url().replace("{z}", "" + CityMesh.ZOOM).replace("{x}", "" + x).replace("{y}", "" + y));
                // Pastikan bisa dibaca sebelum menimpa data lama.
                final Mvt m = Mvt.read(unzip(b));
                if (m.roads.isEmpty() && bundled.contains(file(x, y).getName())) throw new IOException("tile kosong");
                save(file(x, y), b);
                work.post(() -> mem.put(k, m));
                ok = true;
            } catch (Exception e) {
                android.util.Log.w("GoldenDash", "tile " + x + "/" + y + ": " + e);
            }
            final boolean fok = ok;
            main.post(() -> {
                pending.remove(k);
                if (fok) {
                    failed.remove(k);
                    dirty = true;
                    request();
                } else {
                    failed.put(k, System.currentTimeMillis());
                }
            });
        });
    }

    /** Alamat tile memuat tanggal data dan berganti tiap pembaruan, jadi ditanyakan dulu (paling sering sehari sekali). */
    private String url() throws Exception {
        SharedPreferences p = ctx.getSharedPreferences("city", Context.MODE_PRIVATE);
        String u = p.getString("url", null);
        if (u != null && Math.abs(System.currentTimeMillis() - p.getLong("at", 0)) < INDEX_AGE) return u;
        try {
            String s = new String(unzip(download(INDEX)), "UTF-8");
            u = new JSONObject(s).getJSONArray("tiles").getString(0);
            if (!u.startsWith("https://")) throw new IOException("alamat tile");
            p.edit().putString("url", u).putLong("at", System.currentTimeMillis()).apply();
        } catch (Exception e) {
            if (u == null) throw e;
        }
        return u;
    }

    private static byte[] download(String url) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(10_000);
        con.setReadTimeout(20_000);
        con.setRequestProperty("User-Agent", AGENT);
        // Diminta sendiri supaya yang disimpan ke disk tetap terkompresi.
        con.setRequestProperty("Accept-Encoding", "gzip");
        try {
            if (con.getResponseCode() != 200) throw new IOException("HTTP " + con.getResponseCode());
            return bytes(con.getInputStream());
        } finally {
            con.disconnect();
        }
    }

    private static byte[] bytes(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(64 * 1024);
            byte[] b = new byte[16 * 1024];
            for (int n; (n = i.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > 12 * 1024 * 1024) throw new IOException("terlalu besar");
            }
            return o.toByteArray();
        }
    }

    private static byte[] unzip(byte[] b) throws IOException {
        if (b.length < 2 || (b[0] & 255) != 0x1f || (b[1] & 255) != 0x8b) return b;
        return bytes(new GZIPInputStream(new ByteArrayInputStream(b)));
    }

    private void save(File f, byte[] b) throws IOException {
        dir.mkdirs();
        File tmp = new File(dir, f.getName() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(b);
        }
        if (!tmp.renameTo(f)) tmp.delete();
        File[] all = dir.listFiles();
        if (all == null) return;
        long total = 0;
        for (File x : all) total += x.length();
        if (total <= DISK_MAX) return;
        Arrays.sort(all, (p, q) -> Long.compare(p.lastModified(), q.lastModified()));
        for (File x : all) {
            if (total <= DISK_MAX * 3 / 4) break;
            total -= x.length();
            x.delete();
        }
    }

    @SuppressWarnings("deprecation")
    private boolean online() {
        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
        return ni != null && ni.isConnected();
    }
}
