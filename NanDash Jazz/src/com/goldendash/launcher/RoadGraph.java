package com.goldendash.launcher;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jaringan jalan di sekitar mobil, dalam meter relatif terhadap pusat mesh (x ke timur, z ke selatan). Dipakai untuk
 * menempelkan posisi GPS ke jalan, dan untuk menebak jalur sampai belokan berikutnya dari notifikasi navigasi
 * (jarak + nama jalan), karena Google Maps tidak membagikan rutenya.
 */
final class RoadGraph {
    static final class Edge {
        float ax, az, bx, bz, width, len;
        int a, b, oneway, rank;
    }

    /** Titik di jalan: ruas, posisi, dan arah jalan (dibalik supaya searah dengan arah mobil). */
    static final class Match {
        Edge edge;
        float x, z, dirX, dirZ;
        boolean forward;
    }

    private static final class Name {
        String name;
        float[] line;
    }

    final List<Edge> edges = new ArrayList<>();
    private final List<List<Edge>> at = new ArrayList<>();
    private final List<float[]> nodes = new ArrayList<>();
    private final Map<Long, Integer> index = new HashMap<>();
    private final List<Name> names = new ArrayList<>();

    /** Lebar jalan per kelas, meter; 0 = tidak digambar. */
    static float width(String cls) {
        if (cls == null) return 0;
        switch (cls) {
            case "motorway":
                return 15;
            case "trunk":
            case "primary":
                return 13;
            case "secondary":
                return 10;
            case "tertiary":
                return 8.5f;
            case "minor":
                return 6;
            case "service":
                return 3.2f;
            default:
                return 0;
        }
    }

    private int node(float x, float z) {
        long k = ((long) Math.round(x * 2) << 32) ^ (Math.round(z * 2) & 0xffffffffL);
        Integer i = index.get(k);
        if (i != null) return i;
        nodes.add(new float[] {x, z});
        at.add(new ArrayList<>());
        index.put(k, nodes.size() - 1);
        return nodes.size() - 1;
    }

    void add(float ax, float az, float bx, float bz, float width, int oneway) {
        float len = (float) Math.hypot(bx - ax, bz - az);
        if (len < 0.05f) return;
        Edge e = new Edge();
        e.ax = ax;
        e.az = az;
        e.bx = bx;
        e.bz = bz;
        e.len = len;
        e.width = width;
        e.oneway = oneway;
        e.a = node(ax, az);
        e.b = node(bx, bz);
        if (e.a == e.b) return;
        edges.add(e);
        at.get(e.a).add(e);
        at.get(e.b).add(e);
    }

    void name(String name, float[] line) {
        Name n = new Name();
        n.name = name;
        n.line = line;
        names.add(n);
    }

    static float distance(float px, float pz, float ax, float az, float bx, float bz) {
        float dx = bx - ax, dz = bz - az, l = dx * dx + dz * dz;
        float t = l == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l));
        return (float) Math.hypot(px - ax - t * dx, pz - az - t * dz);
    }

    /** Jalan terdekat yang searah; null bila tidak ada dalam 24 m (parkiran, jalan belum terpetakan). heading NaN = belum tahu. */
    Match match(float x, float z, float heading) {
        Edge best = null;
        float score = 24;
        boolean fwd = true;
        float hx = (float) Math.sin(heading), hz = (float) -Math.cos(heading);
        boolean known = !Float.isNaN(heading);
        for (Edge e : edges) {
            if (Math.min(e.ax, e.bx) - 24 > x || Math.max(e.ax, e.bx) + 24 < x
                    || Math.min(e.az, e.bz) - 24 > z || Math.max(e.az, e.bz) + 24 < z) continue;
            float s = distance(x, z, e.ax, e.az, e.bx, e.bz) + (e.width < 5 ? 5 : 0);
            boolean f = e.oneway >= 0;
            if (known) {
                float dot = ((e.bx - e.ax) * hx + (e.bz - e.az) * hz) / e.len;
                f = dot >= 0;
                // Berpotongan tegak lurus hampir pasti bukan jalan yang sedang dilalui.
                s += (1 - Math.abs(dot)) * 22;
                if (e.oneway != 0 && f != e.oneway > 0) s += 8;
            }
            if (s < score) {
                score = s;
                best = e;
                fwd = f;
            }
        }
        if (best == null) return null;
        Match m = new Match();
        float dx = best.bx - best.ax, dz = best.bz - best.az;
        float t = Math.max(0, Math.min(1, ((x - best.ax) * dx + (z - best.az) * dz) / (best.len * best.len)));
        m.edge = best;
        m.forward = fwd;
        m.x = best.ax + dx * t;
        m.z = best.az + dz * t;
        m.dirX = (fwd ? dx : -dx) / best.len;
        m.dirZ = (fwd ? dz : -dz) / best.len;
        return m;
    }

    String nameOf(Edge e) {
        float mx = (e.ax + e.bx) / 2, mz = (e.az + e.bz) / 2, best = 10;
        String out = null;
        for (Name n : names) {
            for (int i = 0; i + 3 < n.line.length; i += 2) {
                float d = distance(mx, mz, n.line[i], n.line[i + 1], n.line[i + 2], n.line[i + 3]);
                if (d < best) {
                    best = d;
                    out = n.name;
                }
            }
        }
        return out;
    }

    /** Kata pokok nama jalan, supaya "Jl. M.H. Thamrin" cocok dengan "Jalan MH. Thamrin". */
    static String plain(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("\\b(jalan|jl|jln|street|st|road|rd|raya)\\b\\.?", " ")
                .replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    static boolean same(String road, String wanted) {
        String a = plain(road), b = plain(wanted);
        return a.length() > 2 && b.length() > 2 && (a.contains(b) || b.contains(a));
    }

    private static final Pattern DIST = Pattern.compile("([\\d]+(?:[.,]\\d+)?)\\s?(km|mi|ft|yd|m)\\b");

    /** "240 m", "1,2 km" → meter; -1 bila bukan jarak. */
    static float meters(String s) {
        if (s == null) return -1;
        Matcher m = DIST.matcher(s.toLowerCase(Locale.ROOT));
        if (!m.find()) return -1;
        float v = Float.parseFloat(m.group(1).replace(',', '.'));
        switch (m.group(2)) {
            case "km":
                return v * 1000;
            case "mi":
                return v * 1609;
            case "ft":
                return v * 0.3048f;
            case "yd":
                return v * 0.9144f;
            default:
                return v;
        }
    }

    /** -1 kiri, 1 kanan, 0 tidak disebut. */
    static int side(String s) {
        if (s == null) return 0;
        String l = " " + s.toLowerCase(Locale.ROOT) + " ";
        if (l.matches(".*\\b(kiri|left)\\b.*")) return -1;
        return l.matches(".*\\b(kanan|right)\\b.*") ? 1 : 0;
    }

    static final class Path {
        /** x, z berurutan mulai dari posisi mobil. */
        float[] pts;
        /** Panjang jalur sampai belokan, meter. */
        float turn;
        /** Belokan ke jalan yang disebut notifikasi benar-benar ditemukan di peta. */
        boolean found;
    }

    /**
     * Jalur dari posisi mobil sampai {@code dist} meter ke depan, lalu masuk ke jalan {@code target} sejauh
     * {@code after} meter. Mengikuti arah paling lurus; di dekat jarak belokan, jalan yang namanya cocok diutamakan.
     */
    Path path(Match from, float dist, String target, int side, float after) {
        List<Float> out = new ArrayList<>();
        out.add(from.x);
        out.add(from.z);
        Path r = new Path();
        r.turn = dist;
        Edge e = from.edge;
        boolean fwd = from.forward;
        float x = from.x, z = from.z, done = 0, limit = dist + after, tol = Math.max(45, dist * 0.22f);
        for (int guard = 0; guard < 600; guard++) {
            float ex = fwd ? e.bx : e.ax, ez = fwd ? e.bz : e.az, step = (float) Math.hypot(ex - x, ez - z);
            if (done + step >= limit) {
                float k = step == 0 ? 0 : (limit - done) / step;
                out.add(x + (ex - x) * k);
                out.add(z + (ez - z) * k);
                break;
            }
            done += step;
            out.add(ex);
            out.add(ez);
            float dx = (fwd ? e.bx - e.ax : e.ax - e.bx) / e.len, dz = (fwd ? e.bz - e.az : e.az - e.bz) / e.len;
            Edge next = null;
            boolean nf = true, turned = false;
            float best = Float.NEGATIVE_INFINITY;
            boolean near = !r.found && done > dist - tol && done < dist + tol;
            for (Edge c : out(fwd ? e.b : e.a, ex, ez, e)) {
                boolean f = start(c, ex, ez);
                if (c.oneway != 0 && f != c.oneway > 0) continue;
                float cx = (f ? c.bx - c.ax : c.ax - c.bx) / c.len, cz = (f ? c.bz - c.az : c.az - c.bz) / c.len;
                float dot = dx * cx + dz * cz, cross = dx * cz - dz * cx;
                if (dot < -0.85f) continue;
                float s = dot * 10 + c.width * 0.12f;
                boolean hit = false;
                if (near && Math.abs(cross) > 0.35f && target != null && same(nameOf(c), target)) {
                    s += 60;
                    hit = true;
                } else if (near && target == null && side != 0 && done > dist - 20 && cross * side > 0.5f) {
                    s += 40;
                    hit = true;
                }
                if (s > best) {
                    best = s;
                    next = c;
                    nf = f;
                    turned = hit;
                }
            }
            if (next == null) break;
            if (turned) {
                r.found = true;
                r.turn = done;
                limit = done + after;
            }
            e = next;
            fwd = nf;
            x = ex;
            z = ez;
        }
        r.pts = new float[out.size()];
        for (int i = 0; i < r.pts.length; i++) r.pts[i] = out.get(i);
        return r;
    }

    /** Ruas lain yang keluar dari simpul; di tepi tile ujung jalan bisa berselisih sedikit, jadi cari juga di dekatnya. */
    private List<Edge> out(int node, float x, float z, Edge from) {
        List<Edge> r = new ArrayList<>();
        for (Edge e : at.get(node)) if (e != from) r.add(e);
        if (!r.isEmpty()) return r;
        for (int i = 0; i < nodes.size(); i++) {
            float[] n = nodes.get(i);
            if (i == node || Math.abs(n[0] - x) > 6 || Math.abs(n[1] - z) > 6) continue;
            for (Edge e : at.get(i)) if (e != from) r.add(e);
        }
        return r;
    }

    private static boolean start(Edge c, float x, float z) {
        return Math.hypot(c.ax - x, c.az - z) <= Math.hypot(c.bx - x, c.bz - z);
    }
}
