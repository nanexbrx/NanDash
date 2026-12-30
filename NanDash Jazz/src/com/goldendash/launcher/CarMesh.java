package com.goldendash.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bentuk Honda Jazz RS (GK5): kulit atas dari profil samping (kap, kaca depan, atap, kaca belakang, bagasi, bumper),
 * dinding samping dengan lengkung roda dan garis bodi, lalu lampu, krom, spoiler, dan velg. Satuan meter; roda di
 * y=0, depan di z negatif. Tiap bahan satu larik {x, y, z, nx, ny, nz} per titik, dengan normal yang dihaluskan.
 */
final class CarMesh {
    static final int PAINT = 0, GLASS = 1, BLACK = 2, TAIL = 3, CHROME = 4, LAMP = 5, PLATE = 6, MATERIALS = 7;
    private static final float AXLE = 1.265f, ARCH = 0.365f, HUB = 0.31f, SILL = 0.2f;

    /** Garis tengah mobil dari bumper depan bawah ke bumper belakang bawah: {z, y}, dan bahan ruas sesudahnya. */
    private static final float[][] LINE = {
        {-1.88f, .2f, BLACK}, {-1.96f, .3f, BLACK}, {-1.985f, .44f, PAINT}, {-1.985f, .58f, BLACK}, {-1.96f, .74f, CHROME},
        {-1.945f, .775f, PAINT}, {-1.86f, .86f, PAINT}, {-1.62f, .965f, PAINT}, {-1.32f, 1.045f, PAINT}, {-1.12f, 1.085f, GLASS},
        {-.8f, 1.245f, GLASS}, {-.5f, 1.375f, GLASS}, {-.24f, 1.462f, PAINT}, {0, 1.502f, PAINT}, {.35f, 1.524f, PAINT},
        {.8f, 1.52f, PAINT}, {1.2f, 1.495f, PAINT}, {1.56f, 1.45f, GLASS}, {1.7f, 1.27f, GLASS}, {1.81f, 1.08f, GLASS},
        {1.86f, .985f, CHROME}, {1.89f, .915f, PAINT}, {1.915f, .8f, PAINT}, {1.93f, .66f, PAINT}, {1.985f, .6f, PAINT},
        {2f, .47f, PAINT}, {1.985f, .34f, PAINT}, {1.95f, .27f, BLACK}, {1.9f, .21f, BLACK}};
    /** Pembagian ke samping, 0 = tengah, 1 = tepi. */
    private static final float[] ACROSS = {0, .2f, .4f, .55f, .66f, .78f, .87f, .94f, 1};

    private final List<float[]>[] tris;

    @SuppressWarnings("unchecked")
    private CarMesh() {
        tris = new List[MATERIALS];
        for (int i = 0; i < MATERIALS; i++) tris[i] = new ArrayList<>();
    }

    static float[][] body() {
        CarMesh m = new CarMesh();
        List<float[]> line = m.line();
        for (int s = -1; s <= 1; s += 2) {
            m.shell(line, s);
            m.side(line, s);
            m.details(s);
        }
        m.middle();
        return m.out(0.72f);
    }

    /** Satu roda di pusatnya, sisi luar ke +x. Bahan: BLACK ban, PAINT celah velg, CHROME jari-jari. */
    static float[][] wheel() {
        CarMesh m = new CarMesh();
        int n = 24;
        for (int i = 0; i < n; i++) {
            float a = (float) (i * 2 * Math.PI / n), b = (float) ((i + 1) * 2 * Math.PI / n);
            float[][] ring = {{-.1f, .27f}, {-.09f, .305f}, {.075f, .305f}, {.1f, .285f}, {.105f, .222f}};
            for (int k = 0; k + 1 < ring.length; k++) {
                m.quad(BLACK, at(ring[k], a), at(ring[k + 1], a), at(ring[k + 1], b), at(ring[k], b));
            }
            // Bibir velg perak, lalu mangkuk gelap di belakang jari-jari.
            m.quad(CHROME, at(new float[] {.105f, .222f}, a), at(new float[] {.1f, .204f}, a), at(new float[] {.1f, .204f}, b), at(new float[] {.105f, .222f}, b));
            m.tri(PAINT, new float[] {.05f, 0, 0}, at(new float[] {.07f, .21f}, a), at(new float[] {.07f, .21f}, b));
        }
        // Lima pasang jari-jari ramping seperti velg RS 16 inci.
        for (int i = 0; i < 5; i++) {
            for (int s = -1; s <= 1; s += 2) {
                float a = (float) (i * 2 * Math.PI / 5), in = a + s * .2f, out = a + s * .27f;
                m.quad(CHROME, at(new float[] {.102f, .05f}, in - .28f), at(new float[] {.102f, .05f}, in + .28f),
                        at(new float[] {.098f, .212f}, out + .075f), at(new float[] {.098f, .212f}, out - .075f));
            }
        }
        for (int i = 0; i < 10; i++) {
            float a = (float) (i * Math.PI / 5), b = (float) ((i + 1) * Math.PI / 5);
            m.tri(CHROME, new float[] {.108f, 0, 0}, at(new float[] {.104f, .056f}, a), at(new float[] {.104f, .056f}, b));
        }
        return m.out(0.8f);
    }

    /** {x, jari-jari} diputar sebesar a di bidang roda. */
    private static float[] at(float[] p, float a) {
        return new float[] {p[0], p[1] * (float) Math.cos(a), p[1] * (float) Math.sin(a)};
    }

    // --- Rumus bentuk ---

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    private static float table(float[][] t, float x) {
        if (x <= t[0][0]) return t[0][1];
        for (int i = 1; i < t.length; i++) {
            if (x <= t[i][0]) return t[i - 1][1] + (t[i][1] - t[i - 1][1]) * (x - t[i - 1][0]) / (t[i][0] - t[i - 1][0]);
        }
        return t[t.length - 1][1];
    }

    /** Garis bodi yang naik dari pintu depan ke lampu belakang. */
    private static float crease(float z) {
        return .74f + .085f * (z + 1.2f) / 2.8f;
    }

    private static float belt(float z) {
        return .965f + .09f * (z + 1.1f) / 2.6f;
    }

    /** Setengah lebar mobil pada tinggi y dan panjang z. */
    private static float half(float y, float z) {
        float c = crease(z), b = belt(z);
        float w = table(new float[][] {{SILL, .775f}, {.32f, .83f}, {.4f, .832f}, {c - .12f, .822f}, {c, .847f}, {b, .806f}, {1.46f, .615f}, {1.6f, .55f}}, y);
        // Lengkung roda sedikit menonjol.
        for (float k : new float[] {-AXLE, AXLE}) {
            float d = (float) Math.hypot(z - k, y - HUB);
            w += .018f * (1 - smooth(ARCH, ARCH + .16f, d)) * (1 - smooth(.6f, 1f, y));
        }
        return w * (1 - .13f * (1 - smooth(-2.05f, -1.25f, z))) * (1 - .05f * smooth(1.45f, 2f, z));
    }

    /** Hidung dan buntut membulat bila dilihat dari atas. */
    private static float wrap(float u, float z) {
        return z + .34f * u * u * u * (1 - smooth(-1.98f, -1.2f, z)) - .15f * u * u * u * u * smooth(1.5f, 1.95f, z);
    }

    private static float[] shellPoint(float u, float s, float[] p) {
        float x = u * half(p[1], p[0]);
        // Atap dan kap melandai di tepinya.
        float drop = p[1] > 1.4f ? .05f : p[1] > .85f && p[0] < -1.1f ? .055f : .012f;
        return new float[] {s * x, p[1] - drop * u * u * u * u, wrap(u, p[0])};
    }

    // --- Bagian ---

    /** Profil dirapatkan supaya lengkung roda dan jendela mulus: {z, y, bahan}. */
    private List<float[]> line() {
        List<float[]> o = new ArrayList<>();
        for (int i = 0; i + 1 < LINE.length; i++) {
            float[] a = LINE[i], b = LINE[i + 1];
            int n = Math.max(1, (int) Math.ceil(Math.abs(b[0] - a[0]) / .065f));
            for (int k = 0; k < n; k++) o.add(new float[] {a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n, a[2]});
        }
        o.add(LINE[LINE.length - 1]);
        return o;
    }

    private void shell(List<float[]> line, int s) {
        for (int i = 0; i + 1 < line.size(); i++) {
            float[] a = line.get(i), b = line.get(i + 1);
            float z = (a[0] + b[0]) / 2, y = (a[1] + b[1]) / 2;
            for (int k = 0; k + 1 < ACROSS.length; k++) {
                float u0 = ACROSS[k], u1 = ACROSS[k + 1], u = (u0 + u1) / 2;
                int m = (int) a[2];
                if (z < 0) {
                    if (m == GLASS && u > .94f) m = PAINT;
                    // Gril hitam di tengah dan lampu depan di sudut; lubang udara bawah tidak sampai ke tepi.
                    if (y > .58f && y < .8f) m = u > .55f ? (y > .67f && (u < .94f || y > .7f) ? LAMP : PAINT) : m;
                    if (y < .44f && u > .78f) m = PAINT;
                } else {
                    // Lampu belakang: blok di sudut dan jalur merah naik di kedua sisi kaca.
                    if (m == GLASS && u > .87f) m = TAIL;
                    if (y > .74f && y < 1.0f && u > .66f) m = TAIL;
                    if (y > .33f && y < .48f && u > .7f && u < .93f) m = BLACK;
                }
                quad(m, shellPoint(u0, s, a), shellPoint(u1, s, a), shellPoint(u1, s, b), shellPoint(u0, s, b));
            }
        }
    }

    private static float bottom(float z) {
        float b = SILL + .02f;
        for (float k : new float[] {-AXLE, AXLE}) {
            float d = Math.abs(z - k);
            if (d < ARCH) b = Math.max(b, HUB + (float) Math.sqrt(ARCH * ARCH - d * d));
        }
        return b;
    }

    /** Tinggi baris-baris dinding samping di satu kolom, dari bawah ke tepi atas kulit. */
    private static float[] rows(float top, float z, float at) {
        float b = Math.min(bottom(at), top), c = crease(z), l = belt(z), up = z > -1.05f && z < 1.6f ? top - .055f : top;
        float[] r = {b, .32f, .4f, c - .12f, c - .03f, c, c + .04f, (c + l) / 2, l, l + .018f, (l + up) / 2, up, top};
        for (int i = 1; i < r.length; i++) r[i] = Math.min(top, Math.max(r[i - 1], r[i]));
        return r;
    }

    private void side(List<float[]> line, int s) {
        for (int i = 0; i + 1 < line.size(); i++) {
            float[] pa = shellPoint(1, 1, line.get(i)), pb = shellPoint(1, 1, line.get(i + 1));
            float[] ra = rows(pa[1], line.get(i)[0], pa[2]), rb = rows(pb[1], line.get(i + 1)[0], pb[2]);
            float z = (line.get(i)[0] + line.get(i + 1)[0]) / 2;
            for (int k = 0; k + 1 < ra.length; k++) {
                float y = (ra[k] + ra[k + 1] + rb[k] + rb[k + 1]) / 4;
                int m = PAINT;
                if (k == 8 && z > -1.02f && z < 1.44f) m = BLACK;
                if ((k == 9 || k == 10) && z > -1.02f && z < 1.44f) m = Math.abs(z - .22f) < .05f || Math.abs(z - 1.08f) < .035f ? BLACK : GLASS;
                if (z > 1.52f && y > .76f && y < 1.05f && y > .76f + (1.8f - z) * .35f) m = TAIL;
                float back = (pa[2] + pb[2]) / 2 + 1.7f;
                if (back < .3f && y > .69f + back * .3f && y < .8f + back * .22f) m = LAMP;
                quad(m, wall(s, ra[k], line.get(i), pa), wall(s, rb[k], line.get(i + 1), pb),
                        wall(s, rb[k + 1], line.get(i + 1), pb), wall(s, ra[k + 1], line.get(i), pa));
            }
        }
    }

    /** Titik dinding; di tepi atas persis sama dengan tepi kulit supaya tidak bercelah. */
    private static float[] wall(int s, float y, float[] p, float[] edge) {
        if (y >= edge[1] - 1e-4f) return new float[] {s * edge[0], edge[1], edge[2]};
        return new float[] {s * half(y, p[0]), y, edge[2]};
    }

    private void details(int s) {
        // Spion sewarna bodi di pangkal pilar depan.
        box(PAINT, s * .93f, 1.05f, -.74f, .2f, .13f, .1f, .8f);
        box(BLACK, s * .84f, 1.0f, -.74f, .1f, .04f, .07f, 1);
        // Rok samping, lubang hitam bumper belakang, dan lampu kabut.
        box(BLACK, s * .8f, .215f, 0, .06f, .05f, 1.75f, 1);
        box(CHROME, s * .842f, .845f, -.02f, .03f, .035f, .17f, 1);
        box(CHROME, s * .842f, .87f, .9f, .03f, .035f, .17f, 1);
        // Ujung spoiler menyambung ke atap.
        List<float[]> w = new ArrayList<>();
        for (float x : new float[] {0, .3f, .52f, .6f}) {
            float in = x > .55f ? .06f : 0;
            w.add(new float[] {s * x, 1.462f - x * x * .09f, 1.5f, s * x, 1.45f - x * x * .1f, 1.83f - x * x * .16f - in, s * x, 1.405f - x * x * .1f, 1.8f - x * x * .16f - in,
                s * x, 1.4f - x * x * .09f, 1.56f});
        }
        for (int i = 0; i + 1 < w.size(); i++) {
            float[] a = w.get(i), b = w.get(i + 1);
            for (int k = 0; k < 4; k++) {
                int j = (k + 1) % 4;
                quad(PAINT, Arrays.copyOfRange(a, k * 3, k * 3 + 3), Arrays.copyOfRange(b, k * 3, k * 3 + 3),
                        Arrays.copyOfRange(b, j * 3, j * 3 + 3), Arrays.copyOfRange(a, j * 3, j * 3 + 3));
            }
        }
    }

    private void middle() {
        // Kolong dan rongga roda.
        box(BLACK, 0, .42f, .08f, 1.36f, .44f, 3.32f, 1);
        box(PLATE, 0, .8f, 1.925f, .46f, .15f, .03f, 1);
        box(CHROME, 0, .81f, 1.942f, .34f, .045f, .012f, 1);
        box(CHROME, 0, .955f, 1.89f, .12f, .1f, .03f, 1);
        box(CHROME, 0, .665f, -1.985f, .13f, .1f, .03f, 1);
        box(PLATE, 0, .5f, -2f, .46f, .12f, .03f, 1);
        box(TAIL, 0, 1.415f, 1.8f, .22f, .02f, .06f, 1);
        // Wiper belakang.
        box(BLACK, .12f, 1.02f, 1.86f, .4f, .025f, .03f, 1);
    }

    /** Balok; sisi atasnya menyempit sebesar taper. */
    private void box(int m, float x, float y, float z, float w, float h, float d, float taper) {
        float[][] p = new float[8][];
        for (int i = 0; i < 8; i++) {
            float k = (i & 2) != 0 ? taper : 1;
            p[i] = new float[] {x + ((i & 1) != 0 ? w : -w) / 2 * k, y + ((i & 2) != 0 ? h : -h) / 2, z + ((i & 4) != 0 ? d : -d) / 2 * k};
        }
        for (int[] f : new int[][] {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}, {2, 3, 7, 6}, {0, 1, 5, 4}}) quad(m, p[f[0]], p[f[1]], p[f[2]], p[f[3]]);
    }

    private void quad(int m, float[] a, float[] b, float[] c, float[] d) {
        tri(m, a, b, c);
        tri(m, a, c, d);
    }

    private void tri(int m, float[] a, float[] b, float[] c) {
        float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        if (nx * nx + ny * ny + nz * nz < 1e-12f) return;
        tris[m].add(new float[] {a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2], nx, ny, nz});
    }

    // --- Normal halus ---

    private static long key(float x, float y, float z) {
        return (Math.round(x * 1000) + 4000L) << 40 | (Math.round(y * 1000) + 4000L) << 20 | (Math.round(z * 1000) + 4000L);
    }

    /** crease: kosinus sudut lipatan; permukaan yang lebih tajam dari itu tetap bersudut. */
    private float[][] out(float crease) {
        // Arah segitiga belum tentu seragam, jadi tetangga yang berlawanan dibalik dulu sebelum dijumlahkan.
        Map<Long, List<float[]>> near = new HashMap<>();
        for (List<float[]> l : tris) {
            for (float[] t : l) {
                for (int i = 0; i < 9; i += 3) {
                    long k = key(t[i], t[i + 1], t[i + 2]);
                    List<float[]> n = near.get(k);
                    if (n == null) near.put(k, n = new ArrayList<>(8));
                    n.add(t);
                }
            }
        }
        float[][] o = new float[MATERIALS][];
        for (int m = 0; m < MATERIALS; m++) {
            o[m] = new float[tris[m].size() * 18];
            int at = 0;
            for (float[] t : tris[m]) {
                float tl = length(t[9], t[10], t[11]);
                for (int i = 0; i < 9; i += 3) {
                    float x = 0, y = 0, z = 0;
                    for (float[] q : near.get(key(t[i], t[i + 1], t[i + 2]))) {
                        float d = (q[9] * t[9] + q[10] * t[10] + q[11] * t[11]) / (tl * length(q[9], q[10], q[11]));
                        if (Math.abs(d) < crease) continue;
                        float s = Math.signum(d);
                        x += q[9] * s;
                        y += q[10] * s;
                        z += q[11] * s;
                    }
                    float l = length(x, y, z);
                    for (float f : new float[] {t[i], t[i + 1], t[i + 2], x / l, y / l, z / l}) o[m][at++] = f;
                }
            }
        }
        return o;
    }

    private static float length(float x, float y, float z) {
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
