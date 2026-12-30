package com.goldendash.launcher;

import android.icu.text.Transliterator;
import android.os.Build;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lirik beraksara lain dalam huruf Latin, tanpa internet. Hangul, kana, dan Kiril memakai aturan di sini; Mandarin, Thai,
 * Arab, India, dan lainnya memakai pengubah aksara bawaan Android 10. Kanji Jepang tidak diubah: bacaannya tergantung
 * katanya, dan pengubah bawaan akan membacanya sebagai Mandarin.
 */
final class Latin {
    private static final String[] LEAD = {"g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h"};
    private static final String[] VOWEL = {"a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo",
        "we", "wi", "yu", "eu", "ui", "i"};
    /** Bunyi akhir suku kata, dan yang pindah ke suku kata berikutnya bila suku itu diawali vokal ("tinggal|pindah"). */
    private static final String[] TAIL = {"", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p",
        "t", "t", "ng", "t", "t", "k", "t", "p", "t"};
    private static final String[] LINK = {"|", "|g", "|kk", "k|s", "|n", "n|j", "|n", "|d", "|r", "l|g", "l|m", "l|b", "l|s", "l|t",
        "l|p", "|r", "|m", "|b", "p|s", "|s", "|ss", "ng|", "|j", "|ch", "|k", "|t", "|p", "|"};

    private static final Map<String, String> KANA = new HashMap<>();
    private static final Map<Character, String> CYR = new HashMap<>();
    private static Transliterator any;

    static {
        String[] rows = {"あいうえお a i u e o", "かきくけこ ka ki ku ke ko", "がぎぐげご ga gi gu ge go", "さしすせそ sa shi su se so",
            "ざじずぜぞ za ji zu ze zo", "たちつてと ta chi tsu te to", "だぢづでど da ji zu de do", "なにぬねの na ni nu ne no",
            "はひふへほ ha hi fu he ho", "ばびぶべぼ ba bi bu be bo", "ぱぴぷぺぽ pa pi pu pe po", "まみむめも ma mi mu me mo",
            "やゆよ ya yu yo", "らりるれろ ra ri ru re ro", "わゐゑを wa i e o", "んゔ n vu", "ぁぃぅぇぉ a i u e o", "ゃゅょゎ ya yu yo wa"};
        for (String r : rows) {
            String[] p = r.split(" ");
            for (int i = 0; i < p[0].length(); i++) KANA.put(p[0].substring(i, i + 1), p[i + 1]);
        }
        String[] lead = {"き ky", "ぎ gy", "し sh", "じ j", "ち ch", "ぢ j", "に ny", "ひ hy", "び by", "ぴ py", "み my", "り ry"};
        for (String l : lead) {
            String k = l.substring(0, 1), v = l.substring(2);
            KANA.put(k + "ゃ", v + "a");
            KANA.put(k + "ゅ", v + "u");
            KANA.put(k + "ょ", v + "o");
        }
        String[] loan = {"しぇ she", "じぇ je", "ちぇ che", "てぃ ti", "でぃ di", "とぅ tu", "どぅ du", "ふぁ fa", "ふぃ fi", "ふぇ fe", "ふぉ fo",
            "うぃ wi", "うぇ we", "うぉ wo", "ゔぁ va", "ゔぃ vi", "ゔぇ ve", "ゔぉ vo", "つぁ tsa"};
        for (String l : loan) KANA.put(l.substring(0, 2), l.substring(3));
        String cy = "а a б b в v г g д d е e ё yo ж zh з z и i й y к k л l м m н n о o п p р r с s т t у u ф f х kh ц ts ч ch ш sh щ shch"
                + " ъ - ы y ь - э e ю yu я ya є ye і i ї yi ґ g ў u ј j љ lj њ nj ћ c ђ dj џ dz ѓ gj ќ kj ѕ dz ә a ғ g қ q ң ng ө o ұ u ү u һ h";
        String[] c = cy.split(" ");
        for (int i = 0; i + 1 < c.length; i += 2) CYR.put(c[i].charAt(0), c[i + 1].equals("-") ? "" : c[i + 1]);
    }

    private Latin() { }

    private static Character.UnicodeScript script(int cp) {
        return Character.UnicodeScript.of(cp);
    }

    static boolean foreign(String s) {
        for (int i = 0, cp; i < s.length(); i += Character.charCount(cp)) {
            cp = s.codePointAt(i);
            if (Character.isLetter(cp) && script(cp) != Character.UnicodeScript.LATIN && script(cp) != Character.UnicodeScript.COMMON) return true;
        }
        return false;
    }

    private static boolean has(String s, Character.UnicodeScript a, Character.UnicodeScript b) {
        for (int i = 0, cp; i < s.length(); i += Character.charCount(cp)) {
            cp = s.codePointAt(i);
            Character.UnicodeScript x = script(cp);
            if (x == a || x == b) return true;
        }
        return false;
    }

    static boolean foreign(LrcLib.Lines l) {
        for (String s : l.text) if (foreign(s)) return true;
        return false;
    }

    private static boolean japanese(LrcLib.Lines l) {
        for (String s : l.text) if (has(s, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)) return true;
        return false;
    }

    /** Bahasa yang ejaan Latin buatan orang jauh lebih baik daripada hasil aturan: layak dicarikan dulu di LRCLIB. */
    static boolean hard(LrcLib.Lines l) {
        for (String s : l.text) {
            for (int i = 0, cp; i < s.length(); i += Character.charCount(cp)) {
                cp = s.codePointAt(i);
                if (!Character.isLetter(cp)) continue;
                Character.UnicodeScript x = script(cp);
                if (x != Character.UnicodeScript.LATIN && x != Character.UnicodeScript.COMMON && x != Character.UnicodeScript.HANGUL
                        && x != Character.UnicodeScript.CYRILLIC && x != Character.UnicodeScript.GREEK) return true;
            }
        }
        return false;
    }

    static LrcLib.Lines of(LrcLib.Lines l) {
        boolean ja = japanese(l);
        String[] out = new String[l.text.length];
        for (int i = 0; i < out.length; i++) out[i] = line(l.text[i], ja);
        return l.with(out);
    }

    static String line(String s, boolean ja) {
        if (!foreign(s) || ja && has(s, Character.UnicodeScript.HAN, Character.UnicodeScript.HAN)) return s;
        String t = cyrillic(hangul(kana(s)));
        if (foreign(t)) t = icu(t);
        t = t.replaceAll("\\s+", " ").trim();
        // Awal baris huruf besar, seperti lirik Latin biasa.
        return t.isEmpty() ? s : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
    }

    // --- Korea ---

    private static String hangul(String s) {
        StringBuilder b = new StringBuilder();
        String carry = null;
        for (int i = 0; i < s.length(); i++) {
            int c = s.charAt(i) - 0xAC00;
            if (c < 0 || c >= 11172) {
                b.append(s.charAt(i));
                carry = null;
                continue;
            }
            int lead = c / 588, v = c % 588 / 28, tail = c % 28;
            b.append(carry != null ? carry : LEAD[lead]).append(VOWEL[v]);
            carry = null;
            int n = i + 1 < s.length() ? s.charAt(i + 1) - 0xAC00 : -1;
            if (n < 0 || n >= 11172) {
                b.append(TAIL[tail]);
                continue;
            }
            int next = n / 588;
            boolean yi = n % 588 / 28 == 20;
            String t = TAIL[tail];
            if (tail == 0) continue;
            if (next == 11) {
                String[] p = LINK[tail].split("\\|", -1);
                b.append(p[0]);
                carry = tail == 21 ? "" : yi && tail == 7 ? "j" : yi && (tail == 25 || tail == 13) ? "ch" : p[1];
            } else if ((tail == 27 || tail == 6 || tail == 15) && (next == 0 || next == 3 || next == 12)) {
                // ㅎ di akhir mengeraskan g, d, j berikutnya.
                b.append(tail == 6 ? "n" : tail == 15 ? "l" : "");
                carry = next == 0 ? "k" : next == 3 ? "t" : "ch";
            } else if (tail == 27 && next == 9) {
                carry = "ss";
            } else if (next == 18 && (t.equals("k") || t.equals("t") || t.equals("p"))) {
                carry = tail == 22 ? "ch" : t;
            } else if (next == 2 || next == 6) {
                if (t.equals("l") && next == 2) {
                    b.append("l");
                    carry = "l";
                } else {
                    b.append(tail == 27 ? "n" : t.equals("k") ? "ng" : t.equals("t") ? "n" : t.equals("p") ? "m" : t);
                    if (tail == 27 && next == 6) b.setLength(b.length() - 1);
                }
            } else if (next == 5) {
                if (t.equals("l") || t.equals("n")) {
                    b.append("l");
                    carry = "l";
                } else {
                    b.append(t.equals("k") ? "ng" : t.equals("t") ? "n" : t.equals("p") ? "m" : t);
                    carry = "n";
                }
            } else {
                b.append(t);
            }
        }
        return b.toString();
    }

    // --- Kana ---

    private static String kana(String s) {
        if (!has(s, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)) return s;
        s = Normalizer.normalize(s, Normalizer.Form.NFKC);
        StringBuilder h = new StringBuilder();
        for (char c : s.toCharArray()) h.append(c >= 'ァ' && c <= 'ヴ' ? (char) (c - 0x60) : c);
        String k = h.toString().replaceAll("は(?=$|[\\s、。？！])", "わ");
        StringBuilder b = new StringBuilder();
        boolean twice = false;
        for (int i = 0; i < k.length(); i++) {
            char c = k.charAt(i);
            if (c == 'っ') {
                twice = true;
                continue;
            }
            if (c == 'ー' || c == '〜') {
                char p = b.length() == 0 ? ' ' : b.charAt(b.length() - 1);
                if ("aiueo".indexOf(p) >= 0) b.append(p);
                continue;
            }
            String r = i + 1 < k.length() ? KANA.get(k.substring(i, i + 2)) : null;
            if (r != null) i++;
            else r = KANA.get(String.valueOf(c));
            if (r == null) {
                b.append(c == '、' ? ", " : c == '。' ? ". " : c == '・' ? " " : String.valueOf(c));
            } else {
                if (twice && "aiueo".indexOf(r.charAt(0)) < 0) b.append(r.startsWith("ch") ? 't' : r.charAt(0));
                b.append(r);
            }
            twice = false;
        }
        return b.toString();
    }

    // --- Kiril ---

    private static String cyrillic(String s) {
        if (!has(s, Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.CYRILLIC)) return s;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i), low = Character.toLowerCase(c);
            String r = CYR.get(low);
            if (r == null) {
                b.append(c);
                continue;
            }
            boolean start = i == 0 || !Character.isLetter(s.charAt(i - 1));
            if (low == 'е' && (start || "аеёиоуыэюяьъ".indexOf(Character.toLowerCase(s.charAt(i - 1))) >= 0)) r = "ye";
            b.append(c == low || r.isEmpty() ? r : r.substring(0, 1).toUpperCase(Locale.ROOT) + r.substring(1));
        }
        return b.toString();
    }

    // --- Lainnya ---

    private static synchronized String icu(String s) {
        if (Build.VERSION.SDK_INT < 29) return s;
        try {
            if (any == null) any = Transliterator.getInstance("Greek-Latin/UNGEGN; Any-Latin");
            boolean thai = has(s, Character.UnicodeScript.THAI, Character.UnicodeScript.THAI);
            return tidy(any.transliterate(s), thai);
        } catch (RuntimeException | LinkageError e) {
            return s;
        }
    }

    /** Tanda nada dan titik dibuang: dibaca sekilas sambil menyetir. */
    static String tidy(String s, boolean thai) {
        String t = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{Mn}+", "").replaceAll("[ʰʹʺʾʿʼ̒·]", "")
                .replace('ı', 'i').replace('đ', 'd').replace('ŋ', 'n').replace('ə', 'e');
        if (thai) t = t.replaceAll("(?<=[bcdfghjklmnpqrstvwyz])x(?![aeiou])", "o").replace("x", "");
        return t;
    }

    // --- Memeriksa versi Latin dari LRCLIB ---

    private static String letters(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }

    /**
     * Seberapa cocok lirik Latin ini dengan bunyi lirik aslinya, 0 sampai 1. Terjemahan bahasa Inggris bernilai rendah,
     * ejaan bunyi bernilai tinggi. Kanji dilewati; yang dibandingkan potongan kananya.
     */
    static double match(LrcLib.Lines original, LrcLib.Lines latin) {
        if (foreign(latin)) return 0;
        boolean ja = japanese(original);
        List<String> parts = new ArrayList<>();
        for (String s : original.text) {
            if (!foreign(s)) continue;
            if (ja) {
                for (String p : s.split("[^\\p{IsHiragana}\\p{IsKatakana}ー]+")) if (p.length() > 1) parts.add(letters(line(p, true)));
            } else {
                String[] w = line(s, false).split("\\s+");
                for (int i = 0; i + 1 < w.length; i++) parts.add(letters(w[i] + w[i + 1]));
            }
        }
        StringBuilder all = new StringBuilder();
        for (String s : latin.text) all.append(letters(s));
        int n = 0, ok = 0;
        for (String p : parts) {
            if (p.length() < 4) continue;
            n++;
            if (all.indexOf(p) >= 0) ok++;
        }
        return n < 4 ? 0 : ok / (double) n;
    }
}
