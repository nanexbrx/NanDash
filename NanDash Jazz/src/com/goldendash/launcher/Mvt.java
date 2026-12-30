package com.goldendash.launcher;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Pembaca Mapbox Vector Tile (skema OpenMapTiles) secukupnya: hanya lapisan dan atribut yang dipakai peta 3D.
 * Tanpa pustaka protobuf. Koordinat hasil dalam satuan tile (0..1; sedikit di luar itu untuk tepi).
 */
final class Mvt {
    static final int LINE = 2, POLYGON = 3;

    static final class Feature {
        int type;
        String cls, name;
        /** 1 = searah gambar, -1 = berlawanan, 0 = dua arah. */
        int oneway;
        float height;
        /** Tiap bagian: x0, y0, x1, y1, ... */
        final List<float[]> parts = new ArrayList<>();
    }

    final List<Feature> roads = new ArrayList<>(), names = new ArrayList<>(), buildings = new ArrayList<>();
    final List<Feature> green = new ArrayList<>(), water = new ArrayList<>();

    private final byte[] b;
    private int p;

    private Mvt(byte[] data) {
        b = data;
    }

    /** Lempar RuntimeException bila datanya rusak; pemanggil memperlakukannya seperti tile yang tidak ada. */
    static Mvt read(byte[] data) {
        Mvt m = new Mvt(data);
        while (m.p < data.length) {
            int key = (int) m.varint();
            if (key >>> 3 == 3 && (key & 7) == 2) {
                int end = m.end();
                m.layer(end);
                m.p = end;
            } else {
                m.skip(key & 7);
            }
        }
        return m;
    }

    private long varint() {
        long r = 0;
        for (int s = 0; s < 64; s += 7) {
            int c = b[p++];
            r |= (long) (c & 127) << s;
            if (c >= 0) return r;
        }
        throw new IllegalStateException("varint");
    }

    private int end() {
        long n = varint();
        if (n < 0 || n > b.length - p) throw new IllegalStateException("panjang");
        return p + (int) n;
    }

    private void skip(int wire) {
        if (wire == 0) varint();
        else if (wire == 1) p += 8;
        else if (wire == 2) p = end();
        else if (wire == 5) p += 4;
        else throw new IllegalStateException("jenis " + wire);
    }

    private String string(int end) {
        String s = new String(b, p, end - p, StandardCharsets.UTF_8);
        p = end;
        return s;
    }

    private void layer(int end) {
        int start = p;
        String name = "";
        int extent = 4096;
        List<String> keys = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        List<int[]> feats = new ArrayList<>();
        while (p < end) {
            int key = (int) varint(), f = key >>> 3;
            if (f == 5) {
                extent = (int) varint();
                continue;
            }
            if ((key & 7) != 2) {
                skip(key & 7);
                continue;
            }
            int e = end();
            if (f == 1) name = string(e);
            else if (f == 2) feats.add(new int[] {p, e});
            else if (f == 3) keys.add(string(e));
            else if (f == 4) values.add(value(e));
            p = e;
        }
        List<Feature> out;
        switch (name) {
            case "transportation":
                out = roads;
                break;
            case "transportation_name":
                out = names;
                break;
            case "building":
                out = buildings;
                break;
            case "landcover":
            case "landuse":
                out = green;
                break;
            case "water":
                out = water;
                break;
            default:
                p = start;
                return;
        }
        if (extent <= 0) throw new IllegalStateException("extent");
        for (int[] r : feats) {
            p = r[0];
            Feature x = feature(r[1], keys, values, extent);
            if (!x.parts.isEmpty()) out.add(x);
        }
    }

    private Object value(int end) {
        Object v = null;
        while (p < end) {
            int key = (int) varint(), f = key >>> 3;
            if (f == 1) {
                v = string(end());
            } else if (f == 2) {
                v = (double) Float.intBitsToFloat((int) fixed(4));
            } else if (f == 3) {
                v = Double.longBitsToDouble(fixed(8));
            } else if (f == 6) {
                long n = varint();
                v = (double) ((n >>> 1) ^ -(n & 1));
            } else if ((key & 7) == 0) {
                v = (double) varint();
            } else {
                skip(key & 7);
            }
        }
        return v;
    }

    private long fixed(int n) {
        long r = 0;
        for (int i = 0; i < n; i++) r |= (b[p++] & 255L) << (8 * i);
        return r;
    }

    private Feature feature(int end, List<String> keys, List<Object> values, int extent) {
        Feature x = new Feature();
        int geom = -1, geomEnd = 0;
        while (p < end) {
            int key = (int) varint(), f = key >>> 3;
            if (f == 2) {
                int e = end();
                while (p < e) {
                    int k = (int) varint(), v = (int) varint();
                    if (k < keys.size() && v < values.size()) attr(x, keys.get(k), values.get(v));
                }
            } else if (f == 3) {
                x.type = (int) varint();
            } else if (f == 4) {
                geomEnd = end();
                geom = p;
                p = geomEnd;
            } else {
                skip(key & 7);
            }
        }
        if (geom < 0) return x;
        p = geom;
        int cx = 0, cy = 0, n = 0;
        float[] cur = new float[32];
        while (p < geomEnd) {
            int cmd = (int) varint(), id = cmd & 7, count = cmd >>> 3;
            if (id == 7) continue;
            for (int i = 0; i < count; i++) {
                int dx = (int) varint(), dy = (int) varint();
                cx += (dx >>> 1) ^ -(dx & 1);
                cy += (dy >>> 1) ^ -(dy & 1);
                if (id == 1) {
                    close(x, cur, n);
                    n = 0;
                }
                if (n + 2 > cur.length) cur = java.util.Arrays.copyOf(cur, cur.length * 2);
                cur[n++] = cx / (float) extent;
                cur[n++] = cy / (float) extent;
            }
        }
        close(x, cur, n);
        return x;
    }

    private static void close(Feature x, float[] cur, int n) {
        if (n >= 4) x.parts.add(java.util.Arrays.copyOf(cur, n));
    }

    private static void attr(Feature x, String k, Object v) {
        if ("class".equals(k)) x.cls = String.valueOf(v);
        else if ("name".equals(k)) x.name = String.valueOf(v);
        else if (!(v instanceof Double)) return;
        else if ("oneway".equals(k)) x.oneway = ((Double) v).intValue();
        else if ("render_height".equals(k)) x.height = ((Double) v).floatValue();
    }
}
