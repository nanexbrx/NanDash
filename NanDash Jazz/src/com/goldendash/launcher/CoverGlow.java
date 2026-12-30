package com.goldendash.launcher;

/**
 * Latar kartu lagu dari warna sampul, meniru cara Apple Music: tiga salinan sampul yang sangat buram berputar pelan
 * pada kecepatan berbeda, dilengkungkan, lalu dibatasi terangnya supaya teks putih selalu terbaca (kontras ≥ 6:1).
 * Dihitung pada {@link #W}×{@link #H} titik saja, lalu diperbesar halus saat digambar.
 */
final class CoverGlow {
    static final int W = 40, H = 34;
    /** Sampul yang sudah diperkecil; makin kecil makin buram. */
    static final int ART = 6;
    /** Luminans tertinggi yang diizinkan: kontras putih 1,05 / (0,11 + 0,05). */
    private static final float MAX = 0.11f;

    /** {x, y, ukuran, detik per putaran, sudut awal} */
    private static final float[][] LAYERS = {{0.5f, 0.5f, 1.75f, 120, 0.3f}, {0.86f, 0.12f, 1.05f, -90, 2.1f}, {0.12f, 0.92f, 0.95f, 70, 4.2f}};

    private final float[] art = new float[ART * ART * 3];
    private float[] shown;

    /** px: ART×ART piksel ARGB. */
    void setArt(int[] px) {
        for (int i = 0; i < ART * ART; i++) {
            art[i * 3] = px[i] >> 16 & 255;
            art[i * 3 + 1] = px[i] >> 8 & 255;
            art[i * 3 + 2] = px[i] & 255;
        }
        shown = null;
    }

    private void sample(float u, float v, float k, float[] c) {
        float x = Math.max(0, Math.min(ART - 1.001f, u * ART - 0.5f)), y = Math.max(0, Math.min(ART - 1.001f, v * ART - 0.5f));
        int x0 = (int) x, y0 = (int) y, i = (y0 * ART + x0) * 3, d = ART * 3;
        float fx = x - x0, fy = y - y0;
        for (int j = 0; j < 3; j++) {
            float a = art[i + j] + (art[i + 3 + j] - art[i + j]) * fx;
            float b = art[i + d + j] + (art[i + d + 3 + j] - art[i + d + j]) * fx;
            c[j] += (a + (b - a) * fy - c[j]) * k;
        }
    }

    /** Satu gambar pada detik {@code t}. Gambar berikutnya dicampur dengan yang sebelumnya supaya geraknya halus. */
    int[] frame(float t) {
        int[] out = new int[W * H];
        float[] now = new float[W * H * 3], c = new float[3];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                float u = (x + 0.5f) / W - 0.5f, v = (y + 0.5f) / H - 0.5f, r = (float) Math.sqrt(u * u + v * v);
                // Puntiran di tengah, melemah ke tepi.
                double tw = 1.5 * Math.max(0, 0.75 - r) * Math.sin(t / 19 + 0.8);
                float co = (float) Math.cos(tw), si = (float) Math.sin(tw);
                float px = (u * co - v * si + 0.06f * (float) Math.sin(v * 7 + t / 11)) * 0.82f + 0.5f;
                float py = (u * si + v * co + 0.06f * (float) Math.sin(u * 6 - t / 13)) * 0.82f + 0.5f;
                c[0] = c[1] = c[2] = 34;
                for (float[] l : LAYERS) {
                    double a = -(t * 2 * Math.PI / l[3] + l[4]);
                    float dx = px - l[0], dy = (py - l[1]) * H / W, ca = (float) Math.cos(a), sa = (float) Math.sin(a);
                    float lu = (dx * ca - dy * sa) / l[2] + 0.5f, lv = (dx * sa + dy * ca) / l[2] + 0.5f;
                    // Tepi tiap salinan memudar supaya tidak terlihat sebagai kotak.
                    float e = 0.5f - Math.max(Math.abs(lu - 0.5f), Math.abs(lv - 0.5f));
                    float k = Math.max(0, Math.min(1, e / 0.22f));
                    if (k > 0) sample(lu, lv, k, c);
                }
                int i = (y * W + x) * 3;
                float g = 0.3f * c[0] + 0.59f * c[1] + 0.11f * c[2];
                float f = 1;
                for (int j = 0; j < 3; j++) c[j] = Math.max(0, Math.min(255, g + (c[j] - g) * 0.95f));
                float lum = 0.2126f * lin(c[0]) + 0.7152f * lin(c[1]) + 0.0722f * lin(c[2]);
                if (lum > MAX * 0.5f) {
                    float want = MAX * 0.5f + MAX * 0.42f * (1 - (float) Math.exp(-(lum - MAX * 0.5f) / (MAX * 0.9f)));
                    f = (float) Math.pow(want / lum, 1 / 2.2);
                }
                for (int j = 0; j < 3; j++) {
                    float n = c[j] * f;
                    now[i + j] = shown == null ? n : shown[i + j] + (n - shown[i + j]) * 0.5f;
                }
                out[y * W + x] = 0xFF000000 | Math.round(now[i]) << 16 | Math.round(now[i + 1]) << 8 | Math.round(now[i + 2]);
            }
        }
        shown = now;
        return out;
    }

    static float lin(float v) {
        v /= 255;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055) / 1.055, 2.4);
    }
}
