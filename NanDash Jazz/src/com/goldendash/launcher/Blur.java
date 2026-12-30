package com.goldendash.launcher;

/** Buram kotak yang diulang; tiga kali sudah menyerupai buram Gauss. */
final class Blur {
    private Blur() { }

    static void box(int[] p, int w, int h, int radius, int times) {
        int[] q = new int[p.length];
        for (int t = 0; t < times; t++) {
            line(p, q, w, h, 1, w, radius);
            line(q, p, h, w, w, 1, radius);
        }
    }

    /** n titik per baris, jarak antartitik step, jarak antarbaris row. */
    private static void line(int[] in, int[] out, int n, int rows, int step, int row, int r) {
        int d = 2 * r + 1;
        for (int j = 0; j < rows; j++) {
            for (int i = 0; i < n; i++) {
                int a = 0, b = 0, c = 0;
                for (int k = -r; k <= r; k++) {
                    int v = in[j * row + Math.max(0, Math.min(n - 1, i + k)) * step];
                    a += v >> 16 & 255;
                    b += v >> 8 & 255;
                    c += v & 255;
                }
                out[j * row + i * step] = 0xFF000000 | (a + r) / d << 16 | (b + r) / d << 8 | (c + r) / d;
            }
        }
    }
}
