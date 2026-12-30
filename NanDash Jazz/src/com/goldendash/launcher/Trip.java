package com.goldendash.launcher;

/**
 * Perjalanan terakhir, dihitung dari titik GPS. Titik GPS hanya datang selama Home tampil, jadi saat aplikasi lain
 * menutupi layar jaraknya diperkirakan lurus dan perjalanannya ditandai kira-kira.
 */
final class Trip {
    /** Berhenti lebih lama dari ini berarti perjalanan berikutnya baru. */
    private static final long REST = 20 * 60_000L, GAP = 30_000;
    private static final double MOVING = 1.5;

    double meters;
    /** Mulai dan terakhir bergerak, jam dinding dalam ms; 0 = belum ada. */
    long start, end;
    boolean rough;
    private double lat, lon;
    private long seen;

    /** Benar bila perjalanannya bertambah. */
    boolean add(double la, double lo, double speed, long ms) {
        if (seen != 0 && ms <= seen) return false;
        double d = seen == 0 ? 0 : distance(lat, lon, la, lo);
        long gap = seen == 0 ? 0 : ms - seen;
        // Lompatan yang mustahil (di atas 200 km/jam) adalah GPS yang salah.
        if (gap > 0 && d / (gap / 1000.0) > 56) {
            if (gap < GAP) return false;
            d = 0;
        }
        boolean moving = speed > MOVING || gap > GAP && d > 300;
        if (seen != 0 && !moving && d < 25) {
            // Diam: titiknya bergoyang sedikit, jangan dijumlahkan.
            seen = ms;
            return false;
        }
        lat = la;
        lon = lo;
        long before = seen;
        seen = ms;
        if (!moving) return false;
        if (end == 0 || ms - end > REST) {
            meters = 0;
            rough = false;
            start = before != 0 && gap <= GAP ? before : ms;
            if (gap > REST) d = 0;
        }
        if (gap > GAP && d > 300) rough = true;
        meters += d;
        end = ms;
        return true;
    }

    static double distance(double a, double b, double c, double d) {
        double x = Math.toRadians(d - b) * Math.cos(Math.toRadians((a + c) / 2)), y = Math.toRadians(c - a);
        return Math.sqrt(x * x + y * y) * 6_371_000;
    }

    long minutes() {
        return Math.round((end - start) / 60_000.0);
    }

    int average() {
        double h = (end - start) / 3_600_000.0;
        return h < 0.005 ? 0 : (int) Math.round(meters / 1000 / h);
    }
}
