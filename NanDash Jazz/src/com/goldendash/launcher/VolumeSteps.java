package com.goldendash.launcher;

/** Urutan permintaan volume ke MCU: satu tingkat tiap kali, dan yang berikutnya baru dikirim setelah dijawab. */
final class VolumeSteps {
    static final int NONE = -1;
    private static final int MAX = 40, TRIES = 3;
    private int target = NONE, asked = NONE, before, misses;
    /** Permintaan terakhir berhenti karena MCU tidak menjawab. */
    boolean failed;

    /** Tingkat tertinggi: yang disebut firmware bila masuk akal, dan tidak pernah di bawah yang sekarang. */
    static int max(int named, int now) {
        return Math.max(named >= 1 && named <= 100 ? named : MAX, now);
    }

    void aim(int level) {
        target = level;
        misses = 0;
        failed = false;
    }

    void stop() {
        target = asked = NONE;
        misses = 0;
    }

    boolean busy() {
        return target != NONE;
    }

    int target() {
        return target;
    }

    /** now: volume MCU sekarang; late: waktu menunggu jawaban habis. Hasilnya tingkat yang harus diminta, atau NONE. */
    int next(int now, boolean late) {
        if (target == NONE) return NONE;
        if (asked != NONE) {
            if (now != before) {
                misses = 0;
            } else if (!late) {
                return NONE;
            } else if (++misses >= TRIES) {
                stop();
                failed = true;
                return NONE;
            }
            asked = NONE;
        }
        if (now == target) {
            stop();
            return NONE;
        }
        before = now;
        return asked = now + (target > now ? 1 : -1);
    }
}
