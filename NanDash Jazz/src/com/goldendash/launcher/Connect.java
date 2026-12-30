package com.goldendash.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.location.Location;
import android.location.LocationManager;
import android.media.session.MediaSession;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * NanDash Connect: menghubungkan {@link WebServer} dengan isi headunit (musik, volume, tujuan, ketikan, pesan).
 * Semua yang menyentuh Android dijalankan di thread utama; thread server hanya menunggu hasilnya.
 */
final class Connect implements WebServer.Host, Media.Listener, Nav.Listener, Loc.Listener {
    interface Listener {
        /** Ada HP yang baru dipasangkan. */
        void onPaired();
    }

    private static final int SONGS = 300, ART = 480;
    private static final long MESSAGE = 3 * 3_600_000L;
    private static Connect instance;

    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final WebServer server;
    private final Trip trip = new Trip();
    private final Runnable tell;
    private boolean watching;
    private Listener listener;
    private Runnable onMessage;
    private String message = "";
    private long messageUntil, tripSaved;
    private float muted = -1;
    private Bitmap artOf;
    private int artId;
    private byte[] artBytes;
    private int artBytesId = -1;

    static Connect get(Context c) {
        if (instance == null) instance = new Connect(c.getApplicationContext());
        return instance;
    }

    private Connect(Context c) {
        ctx = c;
        prefs = c.getSharedPreferences("connect", Context.MODE_PRIVATE);
        server = new WebServer(this, prefs.getStringSet("phones", new HashSet<>()));
        tell = server::changed;
        trip.meters = prefs.getFloat("tripM", 0);
        trip.start = prefs.getLong("tripA", 0);
        trip.end = prefs.getLong("tripB", 0);
        trip.rough = prefs.getBoolean("tripR", false);
    }

    boolean enabled() {
        return prefs.getBoolean("on", true);
    }

    void enable(boolean on) {
        prefs.edit().putBoolean("on", on).apply();
        if (on) start();
        else server.stop();
    }

    /** Aman dipanggil berulang. */
    void start() {
        if (!watching) {
            watching = true;
            Loc.get(ctx).add(this);
            Media.get(ctx).add(this);
            Nav.add(this);
            ContentObserver o = new ContentObserver(main) {
                @Override public void onChange(boolean self) {
                    changed();
                }
            };
            ctx.getContentResolver().registerContentObserver(Settings.System.CONTENT_URI, true, o);
        }
        if (enabled()) server.start(WebServer.PORT);
    }

    /** Kabari HP; perubahan beruntun digabung. */
    void changed() {
        if (!server.running()) return;
        main.removeCallbacks(tell);
        main.postDelayed(tell, 60);
    }

    int phones() {
        return server.phones();
    }

    void forget() {
        new Thread(server::forget, "connect-forget").start();
    }

    void listen(Listener l) {
        listener = l;
    }

    // --- QR ---

    /** Alamat untuk HP, dengan kode sekali pakai; null bila headunit tidak di jaringan mana pun. */
    String url() {
        String a = Hotspot.address(Hotspot.on(ctx));
        return a == null ? null : "http://" + a + ":" + WebServer.PORT + "/#k=" + server.open();
    }

    void closeCode() {
        server.closeCode();
    }

    // --- Pesan di kartu jam ---

    String message() {
        if (!message.isEmpty() && SystemClock.elapsedRealtime() > messageUntil) message = "";
        return message;
    }

    void onMessage(Runnable r) {
        onMessage = r;
    }

    // --- Pendengar ---

    @Override public void onMediaChanged() {
        changed();
    }

    @Override public void onNavChanged() {
        changed();
    }

    @Override public void onLocation(Location l) {
        if (!LocationManager.GPS_PROVIDER.equals(l.getProvider())) return;
        if (!trip.add(l.getLatitude(), l.getLongitude(), l.hasSpeed() ? l.getSpeed() : 0, l.getTime())) return;
        long now = SystemClock.elapsedRealtime();
        if (now - tripSaved < 20_000) return;
        tripSaved = now;
        prefs.edit().putFloat("tripM", (float) trip.meters).putLong("tripA", trip.start).putLong("tripB", trip.end)
                .putBoolean("tripR", trip.rough).apply();
        changed();
    }

    // --- WebServer.Host ---

    private <T> T ask(Callable<T> c, T otherwise) {
        FutureTask<T> f = new FutureTask<>(c);
        main.post(f);
        try {
            return f.get(3, TimeUnit.SECONDS);
        } catch (Exception e) {
            f.cancel(false);
            return otherwise;
        }
    }

    @Override public byte[] file(String name) throws IOException {
        try (InputStream in = ctx.getAssets().open("ip/" + name)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return o.toByteArray();
        }
    }

    @Override public String state() {
        return ask(this::snapshot, "\"busy\":true");
    }

    private String snapshot() {
        Media m = Media.get(ctx);
        boolean has = Media.allowed(ctx) && m.has();
        String title = has ? m.title() : null;
        Bitmap art = has ? m.art() : null;
        if (art != artOf) {
            artOf = art;
            artId = art == null ? 0 : (int) (SystemClock.elapsedRealtime() & 0x3FFFFFFF) + 1;
        }
        StringBuilder b = new StringBuilder();
        b.append("\"title\":").append(WebServer.quote(title)).append(",\"artist\":").append(WebServer.quote(has ? m.artist() : null))
                .append(",\"dur\":").append(has ? m.duration() : 0).append(",\"pos\":").append(has ? m.position() : 0)
                .append(",\"play\":").append(has && m.playing()).append(",\"shuf\":").append(has && m.shuffled())
                .append(",\"art\":").append(artId);
        List<MediaSession.QueueItem> q = has ? m.queue() : new ArrayList<>();
        int at = has ? m.queueIndex() : -1;
        long id = 7;
        for (int i = 0; i < Math.min(SONGS, q.size()); i++) id = id * 31 + q.get(i).getQueueId();
        b.append(",\"q\":").append(q.isEmpty() ? 0 : Math.abs(id % 1_000_000_007L) + 1).append(",\"song\":")
                .append(at < 0 ? -1 : q.get(at).getQueueId());
        float v = SliderCard.volumeNow(ctx);
        // Saat dibisukan volumenya masih turun bertahap; jangan dikira dinaikkan lagi dari knob.
        if (v > 0.01f && !SliderCard.turning()) muted = -1;
        b.append(String.format(Locale.US, ",\"vol\":%.3f,\"mute\":%b", muted >= 0 ? muted : v, muted >= 0));
        b.append(",\"nav\":").append(Nav.active ? WebServer.quote(Nav.primary + (Nav.secondary == null ? "" : ", " + Nav.secondary)) : "null");
        b.append(",\"msg\":").append(WebServer.quote(message()));
        int k = TypeService.on() ? TypeService.kind() : -1;
        String pkg = k > 0 ? TypeService.app() : null;
        Apps.App app = pkg == null ? null : Apps.get(ctx).find(pkg);
        b.append(",\"field\":").append(k).append(",\"app\":").append(WebServer.quote(app == null ? null : app.label));
        if (trip.end > 0) {
            b.append(String.format(Locale.US, ",\"trip\":{\"km\":%.1f,\"min\":%d,\"avg\":%d,\"rough\":%b,\"now\":%b}", trip.meters / 1000,
                    trip.minutes(), trip.average(), trip.rough, System.currentTimeMillis() - trip.end < 5 * 60_000L));
        }
        Location l = Loc.get(ctx).last();
        if (l != null) b.append(String.format(Locale.US, ",\"at\":{\"lat\":%.6f,\"lon\":%.6f,\"ms\":%d}", l.getLatitude(), l.getLongitude(), l.getTime()));
        return b.toString();
    }

    @Override public String queue() {
        return ask(() -> {
            Media m = Media.get(ctx);
            StringBuilder b = new StringBuilder("\"name\":").append(WebServer.quote(m.queueTitle())).append(",\"songs\":[");
            List<MediaSession.QueueItem> q = Media.allowed(ctx) ? m.queue() : new ArrayList<>();
            for (int i = 0; i < Math.min(SONGS, q.size()); i++) {
                CharSequence t = q.get(i).getDescription().getTitle(), a = q.get(i).getDescription().getSubtitle();
                b.append(i == 0 ? "" : ",").append("[\"").append(q.get(i).getQueueId()).append("\",")
                        .append(WebServer.quote(t == null ? "Unknown song" : t.toString())).append(",")
                        .append(WebServer.quote(a == null ? "" : a.toString())).append("]");
            }
            return b.append("]").toString();
        }, "\"songs\":[]");
    }

    @Override public byte[] art() {
        final int[] id = new int[1];
        Bitmap b = ask(() -> {
            id[0] = artId;
            return artOf;
        }, null);
        if (b == null) return null;
        synchronized (this) {
            if (artBytesId == id[0]) return artBytes;
            try {
                float k = Math.min(1f, ART / (float) Math.max(b.getWidth(), b.getHeight()));
                Bitmap s = b.getConfig() == Bitmap.Config.ARGB_8888 || b.getConfig() == Bitmap.Config.RGB_565 ? b
                        : b.copy(Bitmap.Config.ARGB_8888, false);
                if (k < 1) s = Bitmap.createScaledBitmap(s, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                s.compress(Bitmap.CompressFormat.JPEG, 82, o);
                artBytes = o.toByteArray();
                artBytesId = id[0];
                return artBytes;
            } catch (RuntimeException e) {
                // Pemutar bisa membuang sampulnya kapan saja.
                return null;
            }
        }
    }

    @Override public void paired() {
        main.post(() -> {
            Trail.add(ctx, "HP dipasangkan, jumlah " + server.phones());
            if (listener != null) listener.onPaired();
        });
    }

    @Override public void save(Set<String> keys) {
        prefs.edit().putStringSet("phones", keys).apply();
    }

    @Override public String act(final String cmd, final String value) {
        if (cmd.equals("go")) return go(value);
        if (cmd.equals("enter")) return enter();
        return ask(() -> run(cmd, value), "The car did not answer in time");
    }

    private String run(String cmd, String value) {
        Media m = Media.get(ctx);
        switch (cmd) {
            case "play":
                if (m.has()) {
                    if (m.playing() != value.equals("1")) m.playPause();
                    return null;
                }
                Activity a = HomeActivity.current();
                if (a == null || !HomeActivity.shown()) return "Open Home on the car screen first";
                SpotifyStart.play(a, busy -> changed());
                return null;
            case "next": m.next(); return none(m);
            case "prev": m.prev(); return none(m);
            case "shuffle": if (m.has() && m.shuffled() != value.equals("1")) m.toggleShuffle(); return none(m);
            case "song": m.playQueue(Long.parseLong(value)); return none(m);
            case "volume": return volume(Float.parseFloat(value));
            case "mute":
                if (value.equals("1")) {
                    float now = SliderCard.volumeNow(ctx);
                    String e = volume(0);
                    if (e == null && now > 0.01f) muted = now;
                    return e;
                }
                return volume(muted > 0 ? muted : 0.3f);
            case "message":
                String t = value.replaceAll("\\s+", " ").trim();
                message = t.length() > 28 ? t.substring(0, 28) : t;
                messageUntil = SystemClock.elapsedRealtime() + MESSAGE;
                if (onMessage != null) onMessage.run();
                changed();
                return null;
            case "type":
                return TypeService.put(value.length() > 500 ? value.substring(0, 500) : value);
            default: return "Unknown command";
        }
    }

    private static String none(Media m) {
        return m.has() ? null : "Nothing is playing in the car";
    }

    private String volume(float v) {
        HomeActivity a = HomeActivity.current();
        if (a == null || !(v >= 0 && v <= 1)) return "The volume cannot be changed right now";
        if (SliderCard.inCall(ctx)) return "The volume cannot be changed during a call";
        a.volume(v);
        muted = -1;
        changed();
        return null;
    }

    // --- Tujuan ---

    /** Alamat untuk Google Maps dari nama tempat atau tautan peta; null bila tautannya bukan peta. */
    static Uri place(String s) {
        s = s.trim();
        if (!s.matches("(?is)^[a-z][a-z0-9+.-]*://.*")) return Uri.parse("google.navigation:q=" + encode(s));
        Uri u = Uri.parse(s);
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        if (!"https".equals(u.getScheme())) return null;
        if (h.equals("maps.apple.com") || h.equals("maps.apple")) {
            for (String k : new String[] {"daddr", "coordinate", "ll", "address", "q"}) {
                String v = u.getQueryParameter(k);
                if (v != null && !v.trim().isEmpty()) return Uri.parse("google.navigation:q=" + encode(v.trim()));
            }
            return null;
        }
        boolean google = h.matches("(www\\.|maps\\.)?google\\.(com|co\\.id)") && (h.startsWith("maps.") || String.valueOf(u.getPath()).startsWith("/maps"));
        return google || h.equals("maps.app.goo.gl") ? u : null;
    }

    private static String encode(String s) {
        return Uri.encode(s).replace("'", "%27");
    }

    private String go(String value) {
        if (value.trim().isEmpty() || value.length() > 1000) return "Enter a place first";
        final String maps = Sidebar.MAPS[0];
        final Uri u = place(value);
        if (u == null) return "This link is not a Maps link";
        Boolean there = ask(() -> Apps.get(ctx).find(maps) != null, false);
        if (!there) return "Google Maps is not installed in the car";
        final Intent i = new Intent(Intent.ACTION_VIEW, u).setPackage(maps).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // Android 10 diam-diam mengabaikan aplikasi yang membuka layar saat tidak tampil; lewat ADB headunit tetap bisa.
        if (!HomeActivity.shown()) {
            String s = u.toString();
            if (s.matches("[A-Za-z0-9:/?&=%.,_+~#@!*()-]+")
                    && shell("am start -a android.intent.action.VIEW -d '" + s + "' -p " + maps)) return null;
        }
        return ask(() -> {
            try {
                ctx.startActivity(i);
                return null;
            } catch (RuntimeException e) {
                return "Google Maps could not open this place";
            }
        }, "The car did not answer in time");
    }

    private String enter() {
        int k = ask(TypeService::kind, TypeService.NONE);
        if (k == TypeService.PASSWORD) return "Passwords are typed on the car screen";
        if (k == TypeService.NONE) return "Tap a text field on the car screen first";
        return shell("input keyevent 66") ? null : "Press search on the car screen";
    }

    private boolean shell(String cmd) {
        if (!LocalAdb.debuggingOn(ctx)) return false;
        final CountDownLatch l = new CountDownLatch(1);
        final int[] r = {LocalAdb.NO_ADB};
        LocalAdb.run(ctx, cmd, null, (result, out) -> {
            r[0] = out.contains("Error") ? LocalAdb.NO_ADB : result;
            l.countDown();
        });
        try {
            return l.await(5, TimeUnit.SECONDS) && r[0] == LocalAdb.DONE;
        } catch (InterruptedException e) {
            return false;
        }
    }
}
