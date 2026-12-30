package com.goldendash.launcher;

/**
 * Gerak kartu tiga sisi: -1 Connect, 0 lagu, 1 playlist. Di antaranya kartu berputar setengah lingkaran dan isinya
 * berganti saat tegak lurus. Pegasnya teredam kritis, meneruskan kecepatan jari, dan bisa ditangkap kapan saja.
 */
final class Flip {
    private static final float STIFF = 11, FASTEST = 7, EDGE = 0.18f;

    /** Letak sekarang (boleh pecahan), kecepatannya per detik, dan tujuannya. */
    float at, speed;
    int to;
    private float start, from;
    private final float[] xs = new float[5];
    private final long[] ts = new long[5];
    private int n;

    /** Sisi yang terlihat. */
    int face() {
        return Math.max(-1, Math.min(1, Math.round(at)));
    }

    /** Putaran kartu dalam derajat, -90 sampai 90; kira-kira nol bila sisinya lurus ke depan. */
    float angle() {
        return -(at - face()) * 180;
    }

    /** 0 lurus ke depan, 1 tegak lurus. */
    float turned() {
        return (float) Math.sin(Math.toRadians(Math.min(90, Math.abs(angle()))));
    }

    void jump(int face) {
        at = to = face;
        speed = 0;
    }

    /** Maju dt detik menuju tujuan; benar bila sudah sampai. */
    boolean step(float dt) {
        dt = Math.max(0, Math.min(0.034f, dt)) / 4;
        for (int i = 0; i < 4; i++) {
            speed += (-STIFF * STIFF * (at - to) - 2 * STIFF * speed) * dt;
            at += speed * dt;
        }
        if (Math.abs(at - to) >= 0.002f || Math.abs(speed) >= 0.02f) return false;
        jump(to);
        return true;
    }

    /** Jari mulai menggeser di x. */
    void grab(float x, long ms) {
        start = x;
        from = at;
        speed = 0;
        n = 0;
        sample(x, ms);
    }

    void drag(float x, float width, long ms) {
        sample(x, ms);
        float p = from - (x - start) / width;
        // Di sisi paling ujung ditahan, bukan berhenti mendadak.
        at = p > 1 ? 1 + (p - 1) * EDGE : p < -1 ? -1 + (p + 1) * EDGE : p;
    }

    /** Jari dilepas: pilih sisi yang dituju, paling jauh satu sisi dari tempat mulai. */
    void release(float width, long ms, boolean cancelled) {
        int last = Math.min(n, xs.length) - 1;
        float v = 0;
        if (!cancelled && last > 0) {
            int b = (n - 1) % xs.length, a = n <= xs.length ? 0 : n % xs.length;
            // Jari yang sempat diam sebelum dilepas tidak melempar kartunya.
            if (ms - ts[b] <= 90) v = -(xs[b] - xs[a]) / width / Math.max(0.016f, (ts[b] - ts[a]) / 1000f);
        }
        int s = Math.round(from);
        to = Math.max(-1, Math.min(1, Math.max(s - 1, Math.min(s + 1, Math.round(at + v * 0.16f)))));
        speed = Math.max(-FASTEST, Math.min(FASTEST, v));
    }

    private void sample(float x, long ms) {
        xs[n % xs.length] = x;
        ts[n % ts.length] = ms;
        n++;
    }
}
