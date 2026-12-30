package com.goldendash.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lirik lagu yang sedang diputar. Dibaca dari penyimpanan dulu; bila belum ada, diambil dari LRCLIB lalu disimpan
 * permanen, jadi lagu yang pernah diputar saat online tetap punya lirik saat offline.
 */
final class Lyrics {
    interface Listener {
        void onLyricsChanged();
    }

    static final int IDLE = 0, LOADING = 1, READY = 2, NONE = 3, OFFLINE = 4;

    private static final long MIN_RETRY = 30_000, MAX_RETRY = 5 * 60_000;
    /** Lebih panjang dari ini hampir pasti podcast atau video, bukan lagu. */
    private static final long MAX_SONG = 15 * 60_000;

    private static Lyrics instance;

    private final File dir;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Listener> listeners = new ArrayList<>();
    /** Lagu yang sudah pasti tidak ada di LRCLIB; ditanyakan lagi setelah headunit dinyalakan ulang. */
    private final Set<String> missing = new HashSet<>();
    /** Lagu yang sudah ditanyakan versi Latinnya; hanya dipakai di utas pembaca. */
    private final Set<String> asked = new HashSet<>();
    private volatile String key;
    private String title, artist;
    private long duration, retry = MIN_RETRY;
    private int state = IDLE;
    private LrcLib.Lines lines;

    private final Runnable again = this::load;

    static Lyrics get(Context c) {
        if (instance == null) instance = new Lyrics(c.getApplicationContext());
        return instance;
    }

    private Lyrics(Context c) {
        dir = new File(c.getFilesDir(), "lyrics");
    }

    void add(Listener l) {
        listeners.add(l);
    }

    void remove(Listener l) {
        listeners.remove(l);
    }

    int state() {
        return state;
    }

    /** Hanya terisi saat READY. */
    LrcLib.Lines lines() {
        return lines;
    }

    /** Lagu yang sedang diputar; aman dipanggil berulang dengan lagu yang sama. */
    void want(String t, String a, long d) {
        boolean song = t != null && a != null && d > 0 && d <= MAX_SONG;
        String k = song ? key(t, a, d) : null;
        if (k == null ? key == null : k.equals(key)) return;
        main.removeCallbacks(again);
        key = k;
        title = t;
        artist = a;
        duration = d;
        lines = null;
        retry = MIN_RETRY;
        if (k == null) state = IDLE;
        else if (missing.contains(k)) state = NONE;
        else load();
    }

    private void load() {
        final String k = key, t = title, a = artist;
        final long d = duration;
        if (k == null) return;
        state = LOADING;
        io.execute(() -> {
            // Lagunya sudah dilewati selagi antre.
            if (!k.equals(key)) return;
            LrcLib.Lines got = null;
            int st;
            long wait = 0;
            try {
                File f = new File(dir, k + ".lrc");
                if (f.exists()) got = LrcLib.parse(read(f));
                File set = new File(dir, key(t, a, 0) + ".set");
                if (got == null && set.exists()) got = LrcLib.parse(pick(read(set), d));
                if (got == null) {
                    String lrc = LrcLib.fetch(t, a, d);
                    got = LrcLib.parse(lrc);
                    if (got != null) save(f, lrc);
                }
                st = got != null ? READY : NONE;
            } catch (LrcLib.Busy e) {
                st = OFFLINE;
                wait = e.waitMs;
            } catch (IOException | RuntimeException e) {
                st = OFFLINE;
            }
            if (got != null && Latin.foreign(got)) got = latin(k, t, a, d, got);
            final LrcLib.Lines fl = got;
            final int fs = st;
            final long fw = wait;
            main.post(() -> done(k, fs, fl, fw));
        });
    }

    /**
     * Aturan: lirik selalu dalam huruf Latin. Hasil aturan sendiri tampil dulu, lalu diganti versi buatan orang dari
     * LRCLIB bila ada; versi itu disimpan, jadi berikutnya langsung dipakai walau offline.
     */
    private LrcLib.Lines latin(String k, String t, String a, long d, LrcLib.Lines original) {
        File f = new File(dir, k + ".latin");
        try {
            LrcLib.Lines saved = f.exists() ? LrcLib.parse(read(f)) : null;
            if (saved != null) return saved;
        } catch (IOException | RuntimeException ignored) { }
        LrcLib.Lines own = Latin.of(original);
        if (!Latin.hard(original) || asked.contains(k)) return own;
        main.post(() -> done(k, READY, own, 0));
        try {
            String s = LrcLib.fetchLatin(t, a, d, original);
            asked.add(k);
            if (s == null) return own;
            save(f, s);
            return LrcLib.parse(s);
        } catch (IOException | RuntimeException e) {
            // Offline: dicoba lagi saat lagunya diputar lagi.
            return own;
        }
    }

    private void done(String k, int st, LrcLib.Lines l, long wait) {
        if (st == NONE) missing.add(k);
        if (!k.equals(key)) return;
        state = st;
        lines = l;
        if (st == OFFLINE) {
            main.postDelayed(again, Math.max(wait, retry));
            retry = Math.min(retry * 2, MAX_RETRY);
        }
        for (Listener x : new ArrayList<>(listeners)) x.onLyricsChanged();
    }

    /**
     * Lirik satu playlist yang disimpan sekaligus: durasi pastinya belum diketahui saat itu, jadi satu berkas ".set"
     * memuat beberapa versi, masing-masing diawali baris "[length:detik]". Dipilih yang durasinya paling dekat.
     */
    static String pick(String set, long durationMs) {
        String out = null;
        double best = LrcLib.MAX_DIFF;
        for (String s : set.split("\\[length:")) {
            int end = s.indexOf(']');
            if (end < 1) continue;
            try {
                double diff = Math.abs(Integer.parseInt(s.substring(0, end).trim()) - durationMs / 1000.0);
                if (diff > best || out != null && diff == best) continue;
                best = diff;
                out = s.substring(end + 1);
            } catch (NumberFormatException ignored) { }
        }
        return out;
    }

    private static String key(String t, String a, long d) {
        String s = (t + "\n" + a + "\n" + Math.round(d / 1000.0)).toLowerCase(Locale.ROOT);
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            return String.format("%040x", new BigInteger(1, h));
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    private static String read(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    /** Lewat file sementara: listrik headunit bisa putus kapan saja saat kontak dimatikan. */
    private void save(File f, String lrc) {
        File tmp = new File(dir, f.getName() + ".tmp");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(lrc.getBytes("UTF-8"));
            out.getFD().sync();
        } catch (IOException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }
}
