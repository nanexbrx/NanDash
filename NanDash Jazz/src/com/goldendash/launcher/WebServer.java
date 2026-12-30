package com.goldendash.launcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

/**
 * Server kecil untuk NanDash Connect: memberikan halaman web ke HP penumpang dan menerima perintahnya. HP harus
 * dipasangkan dulu dengan kode acak di QR, yang hanya berlaku selama kartu Connect tampil. Setelah itu HP memegang
 * kunci sendiri dan menyertakannya di setiap permintaan. Tidak memakai Android, supaya bisa dites di laptop.
 */
final class WebServer {
    static final int PORT = 8088;
    static final int MAX_PHONES = 12;
    private static final int MAX_BODY = 8 * 1024, MAX_HEAD = 8 * 1024, WAIT = 20_000, THREADS = 24;

    /** Isi mobilnya. Semua dipanggil dari thread server. */
    interface Host {
        /** Berkas halaman ("index.html", "icon.png"); null bila tidak ada. */
        byte[] file(String name) throws IOException;

        /** Keadaan sekarang, isi objek JSON tanpa kurung kurawal. */
        String state();

        String queue();

        /** Sampul lagu (JPEG), null bila tidak ada. */
        byte[] art();

        /** Jalankan perintah; null bila berhasil, atau alasan yang bisa ditampilkan. */
        String act(String cmd, String value);

        void paired();

        void save(Set<String> keys);
    }

    private final Host host;
    private final SecureRandom random = new SecureRandom();
    private final Set<String> keys = new LinkedHashSet<>();
    private final Map<String, byte[]> zipped = new HashMap<>();
    private final Object changed = new Object();
    private ServerSocket socket;
    private ThreadPoolExecutor pool;
    private volatile boolean running;
    private long version = System.currentTimeMillis();
    private String code;

    WebServer(Host h, Set<String> saved) {
        host = h;
        if (saved != null) keys.addAll(saved);
    }

    synchronized void start(final int port) {
        if (running) return;
        running = true;
        pool = new ThreadPoolExecutor(THREADS, THREADS, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(64), r -> {
            Thread t = new Thread(r, "connect");
            t.setDaemon(true);
            // Pekerjaannya kecil; dengan prioritas rendah jawabannya tertahan beberapa detik saat Maps sedang sibuk.
            t.setPriority(Thread.NORM_PRIORITY);
            return t;
        });
        pool.allowCoreThreadTimeOut(true);
        final ThreadPoolExecutor p = pool;
        Thread t = new Thread(() -> listen(port, p), "connect-listen");
        t.setDaemon(true);
        t.start();
    }

    synchronized void stop() {
        running = false;
        close(socket);
        socket = null;
        if (pool != null) pool.shutdownNow();
        pool = null;
    }

    boolean running() {
        return running;
    }

    private void listen(int port, ThreadPoolExecutor p) {
        while (running && !p.isShutdown()) {
            ServerSocket s = null;
            try {
                s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(port), 50);
                synchronized (this) {
                    if (p.isShutdown()) return;
                    socket = s;
                }
                while (!p.isShutdown()) {
                    final Socket c = s.accept();
                    try {
                        p.execute(() -> serve(c));
                    } catch (RejectedExecutionException e) {
                        close(c);
                    }
                }
            } catch (IOException e) {
                // Port masih dipakai atau jaringan baru saja berganti (mobil baru bangun): coba lagi.
                if (p.isShutdown()) return;
                try {
                    Thread.sleep(3000);
                } catch (InterruptedException x) {
                    return;
                }
            } finally {
                close(s);
            }
        }
    }

    private static void close(java.io.Closeable c) {
        try {
            if (c != null) c.close();
        } catch (IOException ignored) { }
    }

    /** Ada yang berubah di mobil: jawab semua HP yang sedang menunggu. */
    void changed() {
        synchronized (changed) {
            version++;
            changed.notifyAll();
        }
    }

    // --- Pasangan ---

    /** Kode untuk QR; tetap sama sampai dipakai atau ditutup. */
    synchronized String open() {
        if (code == null) code = secret(12);
        return code;
    }

    synchronized void closeCode() {
        code = null;
    }

    synchronized int phones() {
        return keys.size();
    }

    void forget() {
        synchronized (this) {
            keys.clear();
            host.save(new LinkedHashSet<>());
        }
        changed();
    }

    private synchronized String pair(String c, String old) {
        if (code == null || c == null || !same(code, c)) return null;
        code = null;
        String k = secret(18);
        // HP yang memindai lagi tidak dihitung dua kali.
        if (known(old)) keys.remove(hash(old));
        // Yang paling lama dipasangkan mengalah.
        while (keys.size() >= MAX_PHONES) keys.remove(keys.iterator().next());
        keys.add(hash(k));
        host.save(new LinkedHashSet<>(keys));
        return k;
    }

    private synchronized boolean known(String k) {
        return k != null && !k.isEmpty() && keys.contains(hash(k));
    }

    private String secret(int bytes) {
        byte[] b = new byte[bytes];
        random.nextBytes(b);
        return hex(b);
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Yang disimpan di headunit hanya sidiknya, bukan kuncinya. */
    private static String hash(String k) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(k.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format(Locale.US, "%02x", x));
        return s.toString();
    }

    // --- HTTP ---

    private void serve(Socket c) {
        try {
            c.setSoTimeout(8000);
            c.setTcpNoDelay(true);
            handle(c.getInputStream(), c.getOutputStream());
        } catch (IOException | RuntimeException ignored) {
            // HP pergi atau mengirim yang aneh; cukup tutup sambungannya.
        } finally {
            close(c);
        }
    }

    private void handle(InputStream in, OutputStream out) throws IOException {
        String[] head = head(in).split("\r\n");
        String[] first = head[0].split(" ");
        if (first.length < 3) return;
        Map<String, String> h = new HashMap<>();
        for (int i = 1; i < head.length; i++) {
            int k = head[i].indexOf(':');
            if (k > 0) h.put(head[i].substring(0, k).trim().toLowerCase(Locale.US), head[i].substring(k + 1).trim());
        }
        // Hanya alamat angka: situs lain tidak bisa menyamar lewat nama domain yang diarahkan ke headunit.
        String at = h.get("host");
        if (at == null || !at.matches("(\\d{1,3}(\\.\\d{1,3}){3}|localhost)(:\\d+)?")) {
            send(out, 403, "text/plain", new byte[0], null);
            return;
        }
        int q = first[1].indexOf('?');
        String path = q < 0 ? first[1] : first[1].substring(0, q);
        Map<String, String> query = form(q < 0 ? "" : first[1].substring(q + 1));
        boolean post = first[0].equals("POST");
        if (!post && !first[0].equals("GET")) {
            send(out, 405, "text/plain", new byte[0], null);
            return;
        }
        Map<String, String> body = new HashMap<>();
        if (post) {
            int n;
            try {
                n = Integer.parseInt(h.containsKey("content-length") ? h.get("content-length") : "0");
            } catch (NumberFormatException e) {
                n = -1;
            }
            if (n < 0 || n > MAX_BODY) {
                send(out, 413, "text/plain", new byte[0], null);
                return;
            }
            byte[] b = new byte[n];
            for (int r = 0; r < n; ) {
                int k = in.read(b, r, n - r);
                if (k < 0) return;
                r += k;
            }
            body = form(new String(b, StandardCharsets.UTF_8));
        }

        if (!post && (path.equals("/") || path.equals("/icon.png"))) {
            page(out, path.equals("/") ? "index.html" : "icon.png", h.get("accept-encoding"));
            return;
        }
        // Header sendiri tidak bisa dikirim halaman dari situs lain tanpa izin server ini.
        String key = h.get("x-nandash");
        if (post && path.equals("/pair")) {
            String k = key == null ? null : pair(body.get("code"), key);
            if (k == null) {
                json(out, 403, "\"error\":\"code\"");
                return;
            }
            json(out, 200, "\"key\":" + quote(k));
            host.paired();
            return;
        }
        if (!known(key)) {
            json(out, 401, "\"error\":\"key\"");
            return;
        }
        if (!post && path.equals("/state")) {
            long v = await(query.get("v"));
            if (!known(key)) json(out, 401, "\"error\":\"key\"");
            else json(out, 200, "\"v\":" + v + "," + host.state());
        } else if (!post && path.equals("/queue")) {
            json(out, 200, host.queue());
        } else if (!post && path.equals("/art")) {
            byte[] a = host.art();
            send(out, a == null ? 404 : 200, "image/jpeg", a == null ? new byte[0] : a, null);
        } else if (post && path.equals("/do")) {
            String cmd = body.get("cmd"), value = body.get("value");
            String error = cmd == null ? "Unknown command" : host.act(cmd, value == null ? "" : value);
            json(out, error == null ? 200 : 409, error == null ? "\"ok\":true" : "\"error\":" + quote(error));
        } else {
            send(out, 404, "text/plain", new byte[0], null);
        }
    }

    /** Tunggu sampai ada yang lebih baru dari yang dipegang HP, paling lama 20 detik. */
    private long await(String has) {
        long v = -1;
        try {
            if (has != null) v = Long.parseLong(has);
        } catch (NumberFormatException ignored) { }
        long end = System.nanoTime() + WAIT * 1_000_000L;
        synchronized (changed) {
            while (running && v == version) {
                long left = (end - System.nanoTime()) / 1_000_000L;
                if (left <= 0) break;
                try {
                    changed.wait(left);
                } catch (InterruptedException e) {
                    break;
                }
            }
            return version;
        }
    }

    private static String head(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int end = 0;
        while (end < 4) {
            int c = in.read();
            if (c < 0 || b.size() > MAX_HEAD) throw new IOException("permintaan tidak lengkap");
            b.write(c);
            end = c == (end % 2 == 0 ? '\r' : '\n') ? end + 1 : c == '\r' ? 1 : 0;
        }
        return new String(b.toByteArray(), StandardCharsets.UTF_8);
    }

    static Map<String, String> form(String s) throws IOException {
        Map<String, String> m = new HashMap<>();
        for (String p : s.split("&")) {
            int k = p.indexOf('=');
            if (k <= 0) continue;
            try {
                m.put(p.substring(0, k), URLDecoder.decode(p.substring(k + 1), "UTF-8"));
            } catch (IllegalArgumentException ignored) { }
        }
        return m;
    }

    private void page(OutputStream out, String name, String accept) throws IOException {
        byte[] b = host.file(name);
        if (b == null) {
            send(out, 404, "text/plain", new byte[0], null);
            return;
        }
        boolean html = name.endsWith(".html");
        boolean zip = html && accept != null && accept.contains("gzip");
        if (zip) {
            synchronized (zipped) {
                byte[] z = zipped.get(name);
                if (z == null) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream();
                    try (GZIPOutputStream g = new GZIPOutputStream(o)) {
                        g.write(b);
                    }
                    zipped.put(name, z = o.toByteArray());
                }
                b = z;
            }
        }
        send(out, 200, html ? "text/html; charset=utf-8" : "image/png", b, zip ? "Content-Encoding: gzip\r\n" : null);
    }

    private static void json(OutputStream out, int status, String fields) throws IOException {
        send(out, status, "application/json; charset=utf-8", ("{" + fields + "}").getBytes(StandardCharsets.UTF_8), null);
    }

    private static void send(OutputStream out, int status, String type, byte[] b, String extra) throws IOException {
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Error") + "\r\nContent-Type: " + type + "\r\nContent-Length: "
                + b.length + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n"
                + "Referrer-Policy: no-referrer\r\nConnection: close\r\n" + (extra == null ? "" : extra) + "\r\n";
        byte[] h = head.getBytes(StandardCharsets.US_ASCII), all = Arrays.copyOf(h, h.length + b.length);
        System.arraycopy(b, 0, all, h.length, b.length);
        out.write(all);
        out.flush();
    }

    /** Teks sebagai string JSON. */
    static String quote(String s) {
        if (s == null) return "null";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32 || c == '<' || c == 0x2028 || c == 0x2029) b.append(String.format(Locale.US, "\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
