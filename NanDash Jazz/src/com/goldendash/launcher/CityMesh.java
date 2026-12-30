package com.goldendash.launcher;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Bentuk kota di sekitar satu titik, dari tile vektor OpenStreetMap: jalan, taman, air, gedung, pohon, dan marka.
 * Titik disimpan sebagai short {x, y, z, bahan} dalam desimeter relatif terhadap pusat. Urutan: bagian datar dulu
 * (cukup itu yang digambar saat navigasi), baru gedung dan pohon.
 */
final class CityMesh {
    static final int ZOOM = 14, ROAD = 1, MAJOR = 2, WALL = 3, GREEN = 4, WATER = 5, ROOF = 6, TRUNK = 7, DASH = 8;
    /** Jangkauan dari pusat, meter. */
    private static final float ROADS = 420, BUILDINGS = 270, MIN_AREA = 55;
    private static final int MAX_BUILDINGS = 1100, MAX_TREES = 110;

    static final class Tile {
        final int x, y;
        final Mvt data;

        Tile(int x, int y, Mvt data) {
            this.x = x;
            this.y = y;
            this.data = data;
        }
    }

    /** Pusat dalam koordinat tile zoom {@link #ZOOM}, dan lebar satu tile dalam meter di lintang itu. */
    final double cx, cy;
    final float scale;
    short[] v = new short[4 * 3 * 4000];
    int n;
    /** Jumlah titik bagian datar, dan jumlah seluruhnya. */
    int flat, total;
    int buildings, trees;
    final RoadGraph graph = new RoadGraph();

    private final List<float[]> footprints = new ArrayList<>();
    private final List<Float> tops = new ArrayList<>();

    private CityMesh(double cx, double cy, float scale) {
        this.cx = cx;
        this.cy = cy;
        this.scale = scale;
    }

    static double tileX(double lon) {
        return (lon + 180) / 360 * (1 << ZOOM);
    }

    static double tileY(double lat) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << ZOOM);
    }

    static float metersPerTile(double lat) {
        return (float) (40075016.7 * Math.cos(Math.toRadians(lat)) / (1 << ZOOM));
    }

    static CityMesh build(List<Tile> tiles, double cx, double cy, float scale) {
        CityMesh m = new CityMesh(cx, cy, scale);
        for (Tile t : tiles) {
            for (Mvt.Feature f : t.data.green) {
                if (f.cls != null && "grass wood park cemetery pitch".contains(f.cls)) m.area(t, f, GREEN, 0.05f);
            }
            for (Mvt.Feature f : t.data.water) m.area(t, f, WATER, 0.1f);
        }
        for (Tile t : tiles) {
            for (Mvt.Feature f : t.data.roads) m.road(t, f);
            for (Mvt.Feature f : t.data.names) {
                if (f.name == null || f.type != Mvt.LINE) continue;
                for (float[] p : f.parts) {
                    float[] l = m.local(t, p);
                    if (near(l, ROADS)) m.graph.name(f.name, l);
                }
            }
        }
        m.dashes();
        m.flat = m.n / 4;
        for (Tile t : tiles) for (Mvt.Feature f : t.data.buildings) m.building(t, f);
        m.trees();
        m.total = m.n / 4;
        m.v = Arrays.copyOf(m.v, m.n);
        return m;
    }

    private float[] local(Tile t, float[] p) {
        float[] o = new float[p.length];
        for (int i = 0; i < p.length; i += 2) {
            o[i] = (float) (t.x + p[i] - cx) * scale;
            o[i + 1] = (float) (t.y + p[i + 1] - cy) * scale;
        }
        return o;
    }

    private static boolean near(float[] l, float r) {
        float x0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, z0 = x0, z1 = x1;
        for (int i = 0; i < l.length; i += 2) {
            x0 = Math.min(x0, l[i]);
            x1 = Math.max(x1, l[i]);
            z0 = Math.min(z0, l[i + 1]);
            z1 = Math.max(z1, l[i + 1]);
        }
        return x0 < r && x1 > -r && z0 < r && z1 > -r;
    }

    private void vertex(float x, float y, float z, int m) {
        if (n + 4 > v.length) v = Arrays.copyOf(v, v.length * 2);
        v[n++] = dm(x);
        v[n++] = dm(y);
        v[n++] = dm(z);
        v[n++] = (short) m;
    }

    private static short dm(float f) {
        return (short) Math.max(-32000, Math.min(32000, Math.round(f * 10)));
    }

    private void tri(int m, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz) {
        vertex(ax, ay, az, m);
        vertex(bx, by, bz, m);
        vertex(cx, cy, cz, m);
    }

    private void flat(int m, float y, float[] t) {
        for (int i = 0; i < t.length; i += 6) tri(m, t[i], y, t[i + 1], t[i + 2], y, t[i + 3], t[i + 4], y, t[i + 5]);
    }

    private void area(Tile t, Mvt.Feature f, int mat, float y) {
        if (f.type != Mvt.POLYGON) return;
        for (float[] p : f.parts) {
            float[] r = open(local(t, p));
            // Cincin berluas negatif adalah lubang: dilewati.
            if (r.length < 6 || r.length > 700 || !near(r, ROADS) || area(r) <= 0) continue;
            flat(mat, y, triangulate(r));
        }
    }

    private void road(Tile t, Mvt.Feature f) {
        float w = RoadGraph.width(f.cls);
        if (f.type != Mvt.LINE || w == 0) return;
        int m = w >= 8 ? MAJOR : ROAD;
        float y = m == MAJOR ? 0.3f : 0.2f, h = w / 2;
        for (float[] part : f.parts) {
            float[] p = local(t, part);
            if (!near(p, ROADS)) continue;
            for (int i = 0; i + 3 < p.length; i += 2) {
                float ax = p[i], az = p[i + 1], bx = p[i + 2], bz = p[i + 3];
                if (Math.min(ax, bx) > ROADS || Math.max(ax, bx) < -ROADS || Math.min(az, bz) > ROADS || Math.max(az, bz) < -ROADS) continue;
                float d = (float) Math.hypot(bx - ax, bz - az);
                if (d < 0.05f) continue;
                graph.add(ax, az, bx, bz, w, f.oneway);
                float nx = -(bz - az) / d * h, nz = (bx - ax) / d * h;
                tri(m, ax - nx, y, az - nz, ax + nx, y, az + nz, bx + nx, y, bz + nz);
                tri(m, ax - nx, y, az - nz, bx + nx, y, bz + nz, bx - nx, y, bz - nz);
                if (w < 5) continue;
                // Sambungan membulat supaya tikungan tidak bercelah.
                for (int k = 0; k < 6; k++) {
                    double g = k * Math.PI / 3, g2 = g + Math.PI / 3;
                    tri(m, bx, y, bz, bx + (float) Math.cos(g) * h, y, bz + (float) Math.sin(g) * h,
                            bx + (float) Math.cos(g2) * h, y, bz + (float) Math.sin(g2) * h);
                }
            }
        }
    }

    /** Marka putus-putus di tengah jalan besar. */
    private void dashes() {
        for (RoadGraph.Edge e : graph.edges) {
            if (e.width < 8 || e.len < 7 || Math.hypot(e.ax, e.az) > 260) continue;
            float dx = (e.bx - e.ax) / e.len, dz = (e.bz - e.az) / e.len, nx = -dz * 0.15f, nz = dx * 0.15f, y = 0.4f;
            for (float s = 2; s + 4 < e.len; s += 9) {
                float ax = e.ax + dx * s, az = e.az + dz * s, bx = ax + dx * 4, bz = az + dz * 4;
                tri(DASH, ax - nx, y, az - nz, ax + nx, y, az + nz, bx + nx, y, bz + nz);
                tri(DASH, ax - nx, y, az - nz, bx + nx, y, bz + nz, bx - nx, y, bz - nz);
            }
        }
    }

    private void building(Tile t, Mvt.Feature f) {
        if (f.type != Mvt.POLYGON) return;
        float h = Math.max(3.5f, Math.min(34, f.height > 0 ? f.height : 5));
        for (float[] part : f.parts) {
            if (buildings >= MAX_BUILDINGS) return;
            float[] r = open(local(t, part));
            if (r.length < 6 || r.length > 160 || Math.hypot(r[0], r[1]) > BUILDINGS || area(r) < MIN_AREA) continue;
            float[] roof = triangulate(r);
            if (roof.length == 0) continue;
            buildings++;
            float top = h + (buildings * 7919 % 5) * 0.35f;
            footprints.add(r);
            tops.add(top);
            flat(ROOF, top, roof);
            for (int i = 0; i < r.length; i += 2) {
                int j = (i + 2) % r.length;
                tri(WALL, r[i], 0, r[i + 1], r[j], 0, r[j + 1], r[j], top, r[j + 1]);
                tri(WALL, r[i], 0, r[i + 1], r[j], top, r[j + 1], r[i], top, r[i + 1]);
            }
        }
    }

    /** Pohon hiasan di tepi jalan besar, hanya di tempat yang bebas dari jalan lain dan gedung. */
    private void trees() {
        for (RoadGraph.Edge e : graph.edges) {
            if (e.width < 8 || Math.hypot(e.ax, e.az) > 210) continue;
            float dx = (e.bx - e.ax) / e.len, dz = (e.bz - e.az) / e.len, off = e.width / 2 + 2.1f;
            // Jaraknya dihitung dari koordinat, bukan dari awal ruas, supaya tetap merata di jalan berruas pendek.
            for (float s = 9 - Math.abs(e.ax + e.az) % 9; s < e.len; s += 36) {
                for (int side = -1; side <= 1; side += 2) {
                    if (trees >= MAX_TREES) return;
                    float x = e.ax + dx * s - dz * off * side, z = e.az + dz * s + dx * off * side;
                    if (!free(x, z)) continue;
                    float k = 0.85f + (trees * 7 % 5) * 0.09f;
                    trees++;
                    cone(x, z, 0, 2.4f * k, 0.22f, 0.16f, TRUNK);
                    cone(x, z, 1.7f * k, 3.2f * k, 1.1f * k, 2.0f * k, GREEN);
                    cone(x, z, 3.2f * k, 4.9f * k, 2.0f * k, 1.3f * k, GREEN);
                    cone(x, z, 4.9f * k, 5.8f * k, 1.3f * k, 0.05f, GREEN);
                }
            }
        }
    }

    private boolean free(float x, float z) {
        for (RoadGraph.Edge e : graph.edges) {
            float w = e.width / 2 + 1.2f;
            if (Math.min(e.ax, e.bx) - w > x || Math.max(e.ax, e.bx) + w < x
                    || Math.min(e.az, e.bz) - w > z || Math.max(e.az, e.bz) + w < z) continue;
            if (RoadGraph.distance(x, z, e.ax, e.az, e.bx, e.bz) < w) return false;
        }
        for (float[] r : footprints) if (Math.abs(r[0] - x) < 120 && Math.abs(r[1] - z) < 120 && inside(r, x, z)) return false;
        return true;
    }

    /** Ada gedung di garis lurus a–b? */
    boolean blocked(float ax, float ay, float az, float bx, float by, float bz) {
        float x0 = Math.min(ax, bx), x1 = Math.max(ax, bx), z0 = Math.min(az, bz), z1 = Math.max(az, bz), low = Math.min(ay, by);
        int steps = 1 + (int) (Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az)) / 1.2);
        for (int k = 0; k < tops.size(); k++) {
            float top = tops.get(k), a0 = Float.MAX_VALUE, a1 = -Float.MAX_VALUE, b0 = a0, b1 = a1;
            if (top < low) continue;
            float[] r = footprints.get(k);
            for (int i = 0; i < r.length; i += 2) {
                a0 = Math.min(a0, r[i]);
                a1 = Math.max(a1, r[i]);
                b0 = Math.min(b0, r[i + 1]);
                b1 = Math.max(b1, r[i + 1]);
            }
            if (a0 > x1 || a1 < x0 || b0 > z1 || b1 < z0) continue;
            for (int i = 0; i <= steps; i++) {
                float t = i / (float) steps;
                if (ay + (by - ay) * t < top && inside(r, ax + (bx - ax) * t, az + (bz - az) * t)) return true;
            }
        }
        return false;
    }

    /** Titik di dalam poligon, atau lebih dekat dari 1,2 m ke tepinya. */
    private static boolean inside(float[] r, float x, float z) {
        boolean in = false;
        for (int i = 0, j = r.length - 2; i < r.length; j = i, i += 2) {
            if (r[i + 1] > z != r[j + 1] > z && x < (r[j] - r[i]) * (z - r[i + 1]) / (r[j + 1] - r[i + 1]) + r[i]) in = !in;
            if (RoadGraph.distance(x, z, r[i], r[i + 1], r[j], r[j + 1]) < 1.2f) return true;
        }
        return in;
    }

    private void cone(float x, float z, float y0, float y1, float r0, float r1, int m) {
        for (int i = 0; i < 6; i++) {
            float c0 = (float) Math.cos(i * Math.PI / 3), s0 = (float) Math.sin(i * Math.PI / 3);
            float c1 = (float) Math.cos((i + 1) * Math.PI / 3), s1 = (float) Math.sin((i + 1) * Math.PI / 3);
            tri(m, x + c0 * r0, y0, z + s0 * r0, x + c1 * r0, y0, z + s1 * r0, x + c1 * r1, y1, z + s1 * r1);
            tri(m, x + c0 * r0, y0, z + s0 * r0, x + c1 * r1, y1, z + s1 * r1, x + c0 * r1, y1, z + s0 * r1);
        }
    }

    /** Buang titik penutup yang sama dengan titik awal. */
    static float[] open(float[] r) {
        int k = r.length;
        if (k >= 4 && r[0] == r[k - 2] && r[1] == r[k - 1]) return Arrays.copyOf(r, k - 2);
        return r;
    }

    static float area(float[] r) {
        double s = 0;
        for (int i = 0, j = r.length - 2; i < r.length; j = i, i += 2) s += (double) r[j] * r[i + 1] - (double) r[i] * r[j + 1];
        return (float) (s / 2);
    }

    /** Pemotongan telinga: poligon sederhana → segitiga {ax, az, bx, bz, cx, cz, ...}. */
    static float[] triangulate(float[] poly) {
        int k = poly.length / 2, o = 0;
        int[] id = new int[k];
        boolean rev = area(poly) < 0;
        for (int i = 0; i < k; i++) id[i] = rev ? k - 1 - i : i;
        float[] out = new float[Math.max(0, k - 2) * 6];
        while (k > 3) {
            boolean cut = false;
            for (int i = 0; i < k; i++) {
                int a = id[(i + k - 1) % k], b = id[i], c = id[(i + 1) % k];
                double x = cross(poly, a, b, c);
                if (x < -1e-4) continue;
                boolean ear = true;
                if (x > 1e-4) {
                    for (int q = 0; q < k && ear; q++) {
                        int p = id[q];
                        if (p == a || p == b || p == c) continue;
                        if (cross(poly, a, b, p) > 1e-4 && cross(poly, b, c, p) > 1e-4 && cross(poly, c, a, p) > 1e-4) ear = false;
                    }
                    if (!ear) continue;
                    o = put(out, o, poly, a, b, c);
                }
                System.arraycopy(id, i + 1, id, i, k - i - 1);
                k--;
                cut = true;
                break;
            }
            if (!cut) break;
        }
        if (k == 3 && cross(poly, id[0], id[1], id[2]) > 1e-4) o = put(out, o, poly, id[0], id[1], id[2]);
        return Arrays.copyOf(out, o);
    }

    private static int put(float[] out, int o, float[] p, int a, int b, int c) {
        for (int i : new int[] {a, b, c}) {
            out[o++] = p[i * 2];
            out[o++] = p[i * 2 + 1];
        }
        return o;
    }

    private static double cross(float[] p, int a, int b, int c) {
        return ((double) p[b * 2] - p[a * 2]) * ((double) p[c * 2 + 1] - p[a * 2 + 1])
                - ((double) p[b * 2 + 1] - p[a * 2 + 1]) * ((double) p[c * 2] - p[a * 2]);
    }
}
