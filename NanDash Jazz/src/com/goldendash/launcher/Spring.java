package com.goldendash.launcher;

/** Pegas teredam kritis: bisa diberi tujuan baru kapan saja tanpa kehilangan kecepatannya. */
final class Spring {
    private final float stiff, near;
    float at, speed, to;

    /** near: jarak yang dianggap sudah sampai. */
    Spring(float stiff, float near) {
        this.stiff = stiff;
        this.near = near;
    }

    void jump(float x) {
        at = to = x;
        speed = 0;
    }

    /** Maju dt detik; benar bila sudah sampai. */
    boolean step(float dt) {
        dt = Math.max(0, Math.min(0.034f, dt)) / 4;
        for (int i = 0; i < 4; i++) {
            speed += (-stiff * stiff * (at - to) - 2 * stiff * speed) * dt;
            at += speed * dt;
        }
        if (Math.abs(at - to) >= near || Math.abs(speed) >= near * 10) return false;
        jump(to);
        return true;
    }
}
