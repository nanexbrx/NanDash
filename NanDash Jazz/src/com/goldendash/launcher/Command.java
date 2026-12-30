package com.goldendash.launcher;

import java.util.Locale;

/** Arti satu ucapan, Indonesia atau Inggris. Hanya aturan kata, tanpa Android, supaya bisa diuji di komputer. */
final class Command {
    enum Kind { NONE, CANCEL, NEXT, PREV, PAUSE, PLAY, TITLE, LIKE, SONG, VOL_UP, VOL_DOWN, VOL_SET, MUTE, LIGHT_UP, LIGHT_DOWN,
        DARK, DAY, TIME, DATE, WEATHER, BALANCE, NAVIGATE, HOME, APPS, SETTINGS, OPEN }

    /** Kata yang tidak menunjuk judul tertentu setelah "putar". */
    private static final String FILLER = " lagu lagunya musik musiknya music song songs the a some dong ya lagi spotify di on my please tolong coba sekarang now ";
    private static final String[] PLACES = {"simpang", "rumah", "bandara", "stasiun", "kota", "kantor", "sekolah", "mal", "pasar", "jalan",
        "kampus", "universitas", "terminal", "hotel", "alun", "masjid", "gereja", "pantai"};

    final Kind kind;
    /** Judul, tujuan, atau nama aplikasi; kosong bila tidak perlu. */
    final String arg;
    /** Persen untuk VOL_SET. */
    final int value;

    private Command(Kind k, String arg, int value) {
        kind = k;
        this.arg = arg;
        this.value = value;
    }

    private static Command of(Kind k) {
        return new Command(k, "", 0);
    }

    static Command parse(String text) {
        String s = " " + text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}%' ]+", " ").replaceAll("\\s+", " ").trim() + " ";
        String[] w = s.trim().split(" ");
        if (s.trim().isEmpty()) return of(Kind.NONE);
        if (w.length <= 3 && any(w, "batal", "cancel") || s.matches(".* (tidak|nggak|enggak|ga|gak|gajadi) ?jadi .*") || s.contains(" never mind ")) return of(Kind.CANCEL);

        int i = at(w, "navigasi", "arahkan", "antar", "antarkan", "rute", "navigate", "directions");
        if (i < 0 && s.matches(".* (bawa|take) (aku|saya|me) .*")) i = at(w, "bawa", "take");
        if (i >= 0) {
            String to = goal(w, i + 1);
            if (!to.isEmpty()) return new Command(Kind.NAVIGATE, to, 0);
        }
        if (any(w, "saldo", "balance")) return of(Kind.BALANCE);

        boolean song = any(w, "lagu", "song", "musik", "music");
        i = at(w, "putar", "puter", "putarkan", "mainkan", "setel", "play");
        if (i >= 0) {
            String rest = rest(w, i + 1);
            boolean which = any(rest.split(" "), "berikut", "selanjut", "sebelum", "tadi", "next", "previous") && rest.split(" ").length <= 2;
            if (!rest.isEmpty() && !which) return new Command(Kind.TITLE, rest, 0);
        }
        if (s.matches(".* (lagu apa|judulnya apa|judul lagu|siapa (yang )?(nyanyi|penyanyi).*|(what|which) song.*|who sings.*) .*")) return of(Kind.SONG);
        if (song && any(w, "suka", "like", "love", "favorit") || s.contains(" like this ")) return of(Kind.LIKE);
        if (any(w, "berikut", "selanjut", "lewati", "skip", "next") || song && any(w, "ganti")) return of(Kind.NEXT);
        if (any(w, "sebelum", "previous") || song && any(w, "tadi", "ulang")) return of(Kind.PREV);

        boolean more = any(w, "besar", "naik", "nai", "keras", "kencang", "tambah", "up", "louder", "raise", "increase", "tinggi");
        boolean less = any(w, "kecil", "turun", "pelan", "kurangi", "down", "quieter", "lower", "decrease", "rendah");
        boolean light = any(w, "layar", "cerah", "kecerahan", "brightness", "screen", "brighter", "dimmer", "redup");
        if (light) {
            if (less || any(w, "redup", "gelap", "dimmer", "dim")) return of(Kind.LIGHT_DOWN);
            if (more || any(w, "terang", "cerah", "brighter")) return of(Kind.LIGHT_UP);
        }
        if (any(w, "mode", "tema", "theme", "darkmode", "darmode")) {
            if (any(w, "gelap", "malam", "dark", "night", "darkmode", "darmode")) return of(Kind.DARK);
            if (any(w, "terang", "siang", "light", "day")) return of(Kind.DAY);
        }
        boolean sound = any(w, "suara", "volume", "sound", "keras", "kencang", "pelan", "louder", "quieter") || song || s.contains(" turn it ");
        if (sound) {
            if (any(w, "volume", "suara", "sound")) {
                int v = percent(s);
                if (v >= 0) return new Command(Kind.VOL_SET, "", v);
            }
            if (any(w, "mute") || any(w, "matikan", "hilangkan") && any(w, "suara", "sound", "volume")) return of(Kind.MUTE);
            if (any(w, "kurang") && any(w, "keras", "kencang", "besar")) return of(Kind.VOL_UP);
            if (s.matches(".* (terlalu|kekerasan|too) .*") && more || any(w, "kekerasan")) return of(Kind.VOL_DOWN);
            if (less) return of(Kind.VOL_DOWN);
            if (more) return of(Kind.VOL_UP);
        }
        if (any(w, "mute")) return of(Kind.MUTE);
        if (s.matches(".* (jam|pukul) berapa .*") || s.contains(" what time ") || s.contains(" the time ")) return of(Kind.TIME);
        if (s.matches(".* (tanggal berapa|hari apa) .*") || s.matches(".* what (day|date) .*") || s.contains(" the date ")) return of(Kind.DATE);
        if (any(w, "cuaca", "hujan", "suhu", "weather", "rain", "raining", "temperature")) return of(Kind.WEATHER);
        if (any(w, "stop", "berhenti", "hentikan", "jeda", "pause") || song && any(w, "matikan")) return of(Kind.PAUSE);

        i = at(w, "buka", "open", "nyalakan", "hidupkan", "jalankan", "masuk", "launch", "start");
        if (s.matches(".* (menu utama|beranda|layar utama|go home|home) .*") && w.length <= 5) return of(Kind.HOME);
        if (i >= 0) {
            String r = rest(w, i + 1);
            if (r.matches("(semua |daftar |all )?(aplikasi|apps)")) return of(Kind.APPS);
            if (r.matches("(pengaturan|setelan|settings?)")) return of(Kind.SETTINGS);
            if (!r.isEmpty()) return new Command(Kind.OPEN, app(r), 0);
            if (any(w, "spotify")) return new Command(Kind.OPEN, "spotify", 0);
            if (song) return of(Kind.PLAY);
        }
        if (any(w, "pengaturan", "settings")) return of(Kind.SETTINGS);
        if (any(w, "lanjut", "lanjutkan", "resume", "continue", "putar", "play", "mainkan")) return of(Kind.PLAY);
        return new Command(Kind.NONE, s.trim(), 0);
    }

    /** Nama aplikasi yang sering salah dengar atau punya nama lain. */
    private static String app(String s) {
        if (s.matches("(google )?(maps?|mep|meps|peta)")) return "maps";
        if (s.matches("sport? ?(tv|ti ?fi|ify)|spo?rt? ?tify|spot ?(tv|ify|i ?fai)|sportivi|spotivi")) return "spotify";
        if (s.matches("yu ?(tub|tup|tube)|you tube")) return "youtube";
        return s;
    }

    /** Imbuhan yang sering terdengar ikut: "seputar", "membesarkan", "lagunya", "turunin". */
    private static boolean same(String heard, String word) {
        if (heard.equals(word)) return true;
        if (word.length() < 4 || heard.length() - word.length() > 6) return false;
        int i = heard.indexOf(word);
        if (i < 0) return false;
        return heard.substring(0, i).matches("|se|di|me|mem|men|meng|ke|ter|ber")
                && heard.substring(i + word.length()).matches("|nya|in|kan|an|lah|kannya|innya|i");
    }

    private static int at(String[] w, String... words) {
        for (int i = 0; i < w.length; i++) for (String x : words) if (same(w[i], x)) return i;
        return -1;
    }

    private static boolean any(String[] w, String... words) {
        return at(w, words) >= 0;
    }

    /** Sisa ucapan tanpa kata pengisi di awal dan akhir. */
    private static String rest(String[] w, int from) {
        int a = from, b = w.length;
        while (a < b && FILLER.contains(" " + w[a] + " ")) a++;
        while (b > a && (w[b - 1].matches("dong|ya|please|tolong|spotify") || b - 1 > a && w[b - 1].matches("di|on"))) b--;
        return join(w, a, b);
    }

    private static String goal(String[] w, int from) {
        int a = from;
        for (int i = from; i < w.length; i++) {
            if (w[i].matches("ke|menuju|to")) {
                a = i + 1;
                break;
            }
        }
        while (a < w.length && w[a].matches("aku|saya|me|dong|ke|to|tuh|the|menuju")) a++;
        if (a >= w.length) return "";
        // "ke simpang" sering tertulis menyatu.
        for (String p : PLACES) if (w[a].startsWith("ke" + p)) w[a] = w[a].substring(2);
        return join(w, a, w.length);
    }

    private static String join(String[] w, int a, int b) {
        StringBuilder o = new StringBuilder();
        for (int i = a; i < b; i++) o.append(i == a ? "" : " ").append(w[i]);
        return o.toString();
    }

    private static int percent(String s) {
        if (s.matches(".* (maksimal|maksimum|penuh|mentok|full|max|maximum) .*")) return 100;
        if (s.matches(".* (setengah|separuh|half) .*")) return 50;
        if (s.matches(".* (minimal|minimum) .*")) return 5;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(" (\\d{1,3})").matcher(s);
        if (m.find()) return Math.min(100, Integer.parseInt(m.group(1)));
        if (s.contains(" seratus ") || s.contains(" hundred ")) return 100;
        String[][] n = {{"sepuluh", "ten"}, {"dua puluh", "twenty"}, {"tiga puluh", "thirty"}, {"empat puluh", "forty"},
            {"lima puluh", "fifty"}, {"enam puluh", "sixty"}, {"tujuh puluh", "seventy"}, {"delapan puluh", "eighty"}, {"sembilan puluh", "ninety"}};
        for (int i = 0; i < n.length; i++) if (s.contains(" " + n[i][0]) || s.contains(" " + n[i][1])) return (i + 1) * 10;
        return -1;
    }
}
