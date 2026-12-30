package com.goldendash.launcher;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Pembuat kode QR kecil: mode byte, koreksi kesalahan M, versi 1 sampai 10 (paling panjang 213 byte). */
final class Qr {
    /** Per versi: jumlah byte koreksi per blok, lalu {jumlah blok, byte data per blok} untuk satu atau dua kelompok. */
    private static final int[][] M = {null, {10, 1, 16}, {16, 1, 28}, {26, 1, 44}, {18, 2, 32}, {24, 2, 43}, {16, 4, 27},
        {18, 4, 31}, {22, 2, 38, 2, 39}, {22, 3, 36, 2, 37}, {26, 4, 43, 1, 44}};
    private static final int[][] ALIGN = {null, {}, {6, 18}, {6, 22}, {6, 26}, {6, 30}, {6, 34}, {6, 22, 38}, {6, 24, 42},
        {6, 26, 46}, {6, 28, 50}};

    final int size;
    private final int version;
    private final boolean[][] on, fixed;

    static Qr of(String text) {
        byte[] d = text.getBytes(StandardCharsets.UTF_8);
        for (int v = 1; v <= 10; v++) if (d.length <= room(v)) return new Qr(v, d);
        throw new IllegalArgumentException("terlalu panjang untuk QR: " + d.length);
    }

    private static int room(int v) {
        return (capacity(v) * 8 - 4 - (v < 10 ? 8 : 16)) / 8;
    }

    private static int capacity(int v) {
        int n = 0;
        for (int i = 1; i < M[v].length; i += 2) n += M[v][i] * M[v][i + 1];
        return n;
    }

    /** Kotak hitam di kolom x, baris y. */
    boolean black(int x, int y) {
        return on[y][x];
    }

    private Qr(int v, byte[] data) {
        version = v;
        size = 17 + 4 * v;
        on = new boolean[size][size];
        fixed = new boolean[size][size];
        patterns();
        place(blocks(bits(data)));
        int best = 0, low = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            mask(m);
            format(m);
            int p = penalty();
            if (p < low) {
                low = p;
                best = m;
            }
            mask(m);
        }
        mask(best);
        format(best);
    }

    // --- Data ---

    private byte[] bits(byte[] d) {
        byte[] out = new byte[capacity(version)];
        int at = put(out, 0, 4, 4);
        at = put(out, at, d.length, version < 10 ? 8 : 16);
        for (byte b : d) at = put(out, at, b & 255, 8);
        at = (at + Math.min(4, out.length * 8 - at) + 7) / 8;
        for (int i = 0; at < out.length; at++, i++) out[at] = (byte) (i % 2 == 0 ? 0xEC : 0x11);
        return out;
    }

    private static int put(byte[] out, int at, int value, int n) {
        for (int i = n - 1; i >= 0; i--, at++) if ((value >> i & 1) != 0) out[at / 8] |= 128 >> at % 8;
        return at;
    }

    /** Bagi menjadi blok, tambahkan koreksi Reed-Solomon, lalu selang-seling. */
    private byte[] blocks(byte[] data) {
        int[] m = M[version];
        int ec = m[0], count = 0, longest = 0;
        for (int i = 1; i < m.length; i += 2) {
            count += m[i];
            longest = Math.max(longest, m[i + 1]);
        }
        byte[][] part = new byte[count][], fix = new byte[count][];
        int k = 0, at = 0;
        for (int i = 1; i < m.length; i += 2) {
            for (int j = 0; j < m[i]; j++, k++) {
                part[k] = Arrays.copyOfRange(data, at, at += m[i + 1]);
                fix[k] = correction(part[k], ec);
            }
        }
        byte[] out = new byte[data.length + count * ec];
        int o = 0;
        for (int i = 0; i < longest; i++) for (byte[] p : part) if (i < p.length) out[o++] = p[i];
        for (int i = 0; i < ec; i++) for (byte[] f : fix) out[o++] = f[i];
        return out;
    }

    private static int times(int a, int b) {
        int r = 0;
        for (; b > 0; b >>= 1) {
            if ((b & 1) != 0) r ^= a;
            a <<= 1;
            if (a > 255) a ^= 0x11D;
        }
        return r;
    }

    private static byte[] correction(byte[] data, int n) {
        int[] g = new int[n];
        g[n - 1] = 1;
        int root = 1;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) g[j] = times(g[j], root) ^ (j + 1 < n ? g[j + 1] : 0);
            root = times(root, 2);
        }
        int[] r = new int[n];
        for (byte b : data) {
            int f = (b & 255) ^ r[0];
            System.arraycopy(r, 1, r, 0, n - 1);
            r[n - 1] = 0;
            for (int j = 0; j < n; j++) r[j] ^= times(g[j], f);
        }
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) out[i] = (byte) r[i];
        return out;
    }

    // --- Gambar ---

    private void set(int x, int y, boolean b) {
        on[y][x] = b;
        fixed[y][x] = true;
    }

    private void patterns() {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        finder(3, 3);
        finder(size - 4, 3);
        finder(3, size - 4);
        int[] a = ALIGN[version];
        for (int i = 0; i < a.length; i++) {
            for (int j = 0; j < a.length; j++) {
                if (i == 0 && j == 0 || i == 0 && j == a.length - 1 || i == a.length - 1 && j == 0) continue;
                for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++)
                    set(a[i] + x, a[j] + y, Math.max(Math.abs(x), Math.abs(y)) != 1);
            }
        }
        format(0);
        if (version < 7) return;
        int r = version;
        for (int i = 0; i < 12; i++) r = r << 1 ^ (r >> 11) * 0x1F25;
        int bits = version << 12 | r;
        for (int i = 0; i < 18; i++) {
            boolean b = (bits >> i & 1) != 0;
            set(size - 11 + i % 3, i / 3, b);
            set(i / 3, size - 11 + i % 3, b);
        }
    }

    private void finder(int cx, int cy) {
        for (int y = -4; y <= 4; y++) {
            for (int x = -4; x <= 4; x++) {
                int px = cx + x, py = cy + y, d = Math.max(Math.abs(x), Math.abs(y));
                if (px >= 0 && px < size && py >= 0 && py < size) set(px, py, d != 2 && d != 4);
            }
        }
    }

    /** Tingkat koreksi M (nilai 0) dan nomor pola, ditulis di dua tempat. */
    private void format(int mask) {
        int r = mask;
        for (int i = 0; i < 10; i++) r = r << 1 ^ (r >> 9) * 0x537;
        int bits = (mask << 10 | r) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean b = (bits >> i & 1) != 0;
            if (i < 6) set(8, i, b);
            else if (i < 8) set(8, i + 1, b);
            else if (i == 8) set(7, 8, b);
            else set(14 - i, 8, b);
            if (i < 8) set(size - 1 - i, 8, b);
            else set(8, size - 15 + i, b);
        }
        set(8, size - 8, true);
    }

    private void place(byte[] d) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < size; v++) {
                for (int j = 0; j < 2; j++) {
                    int x = right - j, y = (right + 1 & 2) == 0 ? size - 1 - v : v;
                    if (fixed[y][x] || i >= d.length * 8) continue;
                    on[y][x] = (d[i / 8] >> 7 - i % 8 & 1) != 0;
                    i++;
                }
            }
        }
    }

    private void mask(int m) {
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (fixed[y][x]) continue;
                boolean f;
                switch (m) {
                    case 0: f = (x + y) % 2 == 0; break;
                    case 1: f = y % 2 == 0; break;
                    case 2: f = x % 3 == 0; break;
                    case 3: f = (x + y) % 3 == 0; break;
                    case 4: f = (x / 3 + y / 2) % 2 == 0; break;
                    case 5: f = x * y % 2 + x * y % 3 == 0; break;
                    case 6: f = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: f = ((x + y) % 2 + x * y % 3) % 2 == 0;
                }
                on[y][x] ^= f;
            }
        }
    }

    /** Makin kecil makin mudah dibaca kamera. */
    private int penalty() {
        int p = 0, dark = 0;
        for (int a = 0; a < 2; a++) {
            for (int i = 0; i < size; i++) {
                int run = 0, seen = 0;
                boolean last = false;
                for (int j = 0; j < size; j++) {
                    boolean b = a == 0 ? on[i][j] : on[j][i];
                    if (a == 0 && b) dark++;
                    run = j > 0 && b == last ? run + 1 : 1;
                    last = b;
                    if (run == 5) p += 3;
                    else if (run > 5) p++;
                    seen = (seen << 1 | (b ? 1 : 0)) & 0x7FF;
                    if (j >= 10 && (seen == 0x5D0 || seen == 0x05D)) p += 40;
                    if (a == 0 && i > 0 && j > 0 && b == on[i - 1][j] && b == on[i][j - 1] && b == on[i - 1][j - 1]) p += 3;
                }
            }
        }
        return p + Math.abs(dark * 20 - size * size * 10) / (size * size) * 10;
    }
}
