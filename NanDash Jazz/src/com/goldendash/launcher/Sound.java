package com.goldendash.launcher;

import java.util.List;
import java.util.Locale;

/**
 * Mencocokkan ucapan dengan nama lewat bunyinya. Pengenal suaranya berbahasa Indonesia, jadi judul Inggris datang
 * tertulis menurut bunyi ("jus dan c" untuk "Just Dance"); ejaan keduanya disederhanakan sebelum dibandingkan.
 */
final class Sound {
    static final class Hit {
        final int index;
        final float score;

        Hit(int index, float score) {
            this.index = index;
            this.score = score;
        }
    }

    private static final String[][] RULES = {
        {"'", ""}, {"\\b5\\b", "lima"}, {"\\bthe\\b", "te"}, {"\\byou\\b", "yu"}, {"\\bmy\\b", "mai"}, {"\\bme\\b", "mi"}, {"\\bby\\b", "bai"},
        {"\\bbye\\b", "bai"}, {"\\bi\\b", "ai"}, {"\\bone\\b", "wan"}, {"\\bto\\b", "tu"}, {"\\btwo\\b", "tu"}, {"\\bsmile\\b", "smail"},
        {"igh", "ai"}, {"tion\\b", "sen"}, {"ph", "f"}, {"sh", "s"}, {"th", "t"}, {"ck", "k"}, {"wh", "w"}, {"\\bkn", "n"}, {"qu", "kw"},
        {"([aiou][bcdfgklmnprstvz])e\\b", "$1"}, {"c(?=[eiy])", "s"}, {"ch", "c"}, {"c(?!h)", "k"}, {"x", "ks"}, {"[zj]", "s"}, {"v", "f"},
        {"ee|ea|ie", "i"}, {"oo|ou", "u"}, {"aw|au", "o"}, {"ow", "o"}, {"ay|ey|ai|ei", "e"}, {"y", "i"}, {"dh", "d"}, {"[^a-z0-9]", ""},
        {"(.)\\1+", "$1"}};

    private Sound() { }

    /** Judul tanpa keterangan: "(feat. ...)", "- Remastered 2011". */
    static String plain(String title) {
        String t = title.replaceAll("\\(.*?\\)|\\[.*?\\]| - .*", " ").replaceAll("\\s+", " ").trim();
        return t.isEmpty() ? title : t;
    }

    static String key(String s) {
        String k = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String[] r : RULES) k = k.replaceAll(r[0], r[1]);
        return k;
    }

    private static String letters(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static String bones(String key) {
        return key.replaceAll("[aeiou]", "").replace('d', 't').replace('b', 'p').replace('g', 'k');
    }

    static float score(String heard, String name) {
        String a = key(heard), b = key(name);
        if (a.isEmpty() || b.isEmpty()) return 0;
        return 0.4f * near(a, b) + 0.3f * near(letters(heard), letters(name)) + 0.3f * near(bones(a), bones(b));
    }

    static Hit best(String heard, List<String> names) {
        int at = -1;
        float top = 0;
        for (int i = 0; i < names.size(); i++) {
            float s = score(heard, names.get(i));
            if (s > top) {
                top = s;
                at = i;
            }
        }
        return new Hit(at, top);
    }

    /** 1 = sama persis, 0 = tidak ada yang sama. */
    private static float near(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 1;
        int[] p = new int[b.length() + 1], c = new int[b.length() + 1];
        for (int j = 0; j < p.length; j++) p[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            c[0] = i;
            for (int j = 1; j < c.length; j++) {
                c[j] = Math.min(Math.min(c[j - 1], p[j]) + 1, p[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
            }
            int[] x = p;
            p = c;
            c = x;
        }
        return 1 - p[b.length()] / (float) Math.max(a.length(), b.length());
    }
}
