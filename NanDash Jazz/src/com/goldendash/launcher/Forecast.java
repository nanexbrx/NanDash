package com.goldendash.launcher;

/**
 * Prakiraan per jam yang disimpan, supaya cuaca tetap ada saat offline (sampai prakiraannya habis).
 * Bentuk simpanannya: "detik awal;suhu,kode,peluang;suhu,kode,peluang;...", satu isian per jam.
 */
final class Forecast {
    static final int NONE = 0, RAIN_AT = 1, RAIN_UNTIL = 2;

    final long start;
    final int[] temp, code, chance;

    Forecast(long start, int[] temp, int[] code, int[] chance) {
        this.start = start;
        this.temp = temp;
        this.code = code;
        this.chance = chance;
    }

    /** Indeks jam yang memuat waktu ini (detik), atau -1 di luar prakiraan. */
    int index(long sec) {
        long i = Math.floorDiv(sec - start, 3600L);
        return i < 0 || i >= temp.length ? -1 : (int) i;
    }

    static boolean wet(int code) {
        return code >= 51 && !(code >= 71 && code <= 77) && code != 85 && code != 86;
    }

    private boolean rain(int i) {
        return wet(code[i]) && chance[i] >= 50;
    }

    /** {jenis, detik}: hujan mulai jam berapa dalam 12 jam ke depan, atau sedang hujan sampai jam berapa. */
    long[] rainHint(long now, boolean rainingNow) {
        int i = index(now);
        if (i < 0) return new long[] {NONE, 0};
        int end = Math.min(temp.length - 1, i + 12);
        if (rainingNow || rain(i)) {
            for (int k = i + 1; k <= end; k++) if (!rain(k)) return new long[] {RAIN_UNTIL, start + k * 3600L};
            return new long[] {NONE, 0};
        }
        for (int k = i + 1; k <= end; k++) if (rain(k)) return new long[] {RAIN_AT, start + k * 3600L};
        return new long[] {NONE, 0};
    }

    String save() {
        StringBuilder b = new StringBuilder().append(start);
        for (int i = 0; i < temp.length; i++) b.append(';').append(temp[i]).append(',').append(code[i]).append(',').append(chance[i]);
        return b.toString();
    }

    static Forecast load(String s) {
        if (s == null || s.isEmpty()) return null;
        try {
            String[] p = s.split(";");
            int n = p.length - 1;
            int[] t = new int[n], c = new int[n], r = new int[n];
            for (int i = 0; i < n; i++) {
                String[] x = p[i + 1].split(",");
                t[i] = Integer.parseInt(x[0]);
                c[i] = Integer.parseInt(x[1]);
                r[i] = Integer.parseInt(x[2]);
            }
            return n == 0 ? null : new Forecast(Long.parseLong(p[0]), t, c, r);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
