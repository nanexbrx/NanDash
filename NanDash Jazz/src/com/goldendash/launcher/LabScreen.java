package com.goldendash.launcher;

import android.Manifest;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.SearchManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.session.MediaController;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tes bahan asisten suara di headunit sebenarnya: cara mana yang bisa memutar playlist Spotify (terutama saat offline),
 * dan apakah mikrofonnya bisa dipakai. Hasilnya tetap tampil walau GoldenDash sempat ditutup sistem.
 */
final class LabScreen extends FrameLayout {
    static final String SPOTIFY = "com.spotify.music";

    private static final int LINK = 0, SESSION = 1, SEARCH = 2;
    private static final String[] WAYS = {"Link", "Media control", "Search by name"};
    private static final String[] WAY_DESC = {"Opens the playlist link in Spotify", "Stays on this screen; Spotify must be running",
        "Asks Spotify to search for the playlist"};
    private static final long TIMEOUT = 20_000;
    private static final int RATE = 16_000, REC_SEC = 4, MAX_LINES = 7;

    private final HomeActivity act;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final LinearLayout rows;
    private final TextView net, log;
    private String selected;
    private boolean busy;

    LabScreen(HomeActivity a) {
        super(a);
        act = a;
        TextView title = Ui.add(this, Ui.text(a, 48, Ui.bold, Ui.TEXT), 140, 30, 600, 60);
        title.setText("Assistant test");
        button(this, 1056, 36, 200, "Back", false, v -> act.go(Sidebar.SETTINGS));

        FrameLayout left = card(128, 104, 550, 366);
        heading(left, "1. Choose a playlist", 28);
        button(left, 340, 14, 190, "Paste link", true, v -> paste());
        ScrollView sv = Ui.add(left, new ScrollView(a), 16, 76, 518, 218);
        rows = new LinearLayout(a);
        rows.setOrientation(LinearLayout.VERTICAL);
        sv.addView(rows);
        TextView hint = Ui.add(left, Ui.text(a, 15, Ui.regular, Ui.TEXT2), 28, 304, 494, 46);
        hint.setSingleLine(false);
        hint.setText("In Spotify, open a playlist › Share › Copy link, then tap Paste link here.");

        FrameLayout right = card(692, 104, 564, 366);
        heading(right, "2. Try playing", 28);
        net = Ui.add(right, Ui.text(a, 16, Ui.medium, Ui.TEXT2), 300, 28, 236, 24);
        net.setGravity(Gravity.END);
        for (int i = 0; i < WAYS.length; i++) {
            final int way = i;
            line(right, 78 + i * 66, WAYS[i], WAY_DESC[i], "Play", v -> play(way));
        }
        line(right, 78 + 3 * 66 + 8, "3. Microphone", "Records " + REC_SEC + " seconds, then plays it back", "Record", v -> mic());

        FrameLayout out = card(128, 484, 1128, 212);
        TextView dev = Ui.add(out, Ui.text(a, 15, Ui.regular, Ui.TEXT2), 28, 12, 950, 20);
        dev.setText(device());
        TextView clear = Ui.add(out, Ui.text(a, 15, Ui.medium, Ui.TEXT), 1000, 4, 108, 36);
        clear.setText("Clear results");
        clear.setGravity(Gravity.CENTER);
        Ui.pressable(clear, 18);
        clear.setOnClickListener(v -> {
            saveLog("");
            refresh();
        });
        log = Ui.add(out, Ui.text(a, 16, Ui.regular, Ui.TEXT), 28, 40, 1072, 162);
        log.setSingleLine(false);
        log.setMaxLines(MAX_LINES);
        refresh();
    }

    private FrameLayout card(float x, float y, float w, float hh) {
        FrameLayout f = Ui.add(this, new FrameLayout(act), x, y, w, hh);
        f.setBackground(Ui.card());
        return f;
    }

    private void heading(FrameLayout p, String s, float x) {
        TextView t = Ui.add(p, Ui.text(act, 22, Ui.medium, Ui.TEXT), x, 24, 300, 30);
        t.setText(s);
    }

    private TextView button(FrameLayout p, float x, float y, float w, String s, boolean accent, View.OnClickListener l) {
        TextView b = Ui.add(p, Ui.text(act, 18, Ui.medium, accent ? Ui.ON_ACCENT : Ui.TEXT), x, y, w, 50);
        b.setGravity(Gravity.CENTER);
        b.setText(s);
        b.setBackground(accent ? Ui.accent(26) : Ui.field(26));
        Ui.pressable(b, 26);
        b.setOnClickListener(l);
        return b;
    }

    private void line(FrameLayout p, float y, String t, String d, String b, View.OnClickListener l) {
        TextView tv = Ui.add(p, Ui.text(act, 19, Ui.medium, Ui.TEXT), 28, y + 3, 380, 25);
        tv.setText(t);
        TextView dv = Ui.add(p, Ui.text(act, 15, Ui.regular, Ui.TEXT2), 28, y + 30, 380, 20);
        dv.setText(d);
        button(p, 416, y, 128, b, true, l);
    }

    void refresh() {
        net.setText(online() ? "Network: connected" : "Network: off");
        String s = act.getSharedPreferences("lab", Context.MODE_PRIVATE).getString("log", "");
        log.setText(s.isEmpty() ? "Test results appear here." : s);
        List<Playlists.Item> l = Playlists.list(act);
        boolean found = false;
        for (Playlists.Item i : l) found |= i.uri.equals(selected);
        if (!found) selected = l.isEmpty() ? null : l.get(0).uri;
        rows.removeAllViews();
        for (Playlists.Item i : l) {
            boolean on = i.uri.equals(selected);
            FrameLayout r = new FrameLayout(act);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.px(518), Ui.px(50));
            lp.bottomMargin = Ui.px(6);
            rows.addView(r, lp);
            TextView n = Ui.add(r, Ui.text(act, 18, Ui.medium, on ? Ui.ON_ACCENT : Ui.TEXT), 0, 0, 460, 50);
            n.setGravity(Gravity.CENTER_VERTICAL);
            n.setPadding(Ui.px(16), 0, Ui.px(16), 0);
            n.setText(i.name);
            n.setBackground(on ? Ui.accent(16) : Ui.field(16));
            Ui.pressable(n, 16);
            n.setOnClickListener(v -> {
                selected = i.uri;
                refresh();
            });
            View x = Ui.add(r, Ui.icon(act, R.drawable.ic_close, Ui.TEXT2), 468, 0, 50, 50);
            x.setPadding(Ui.px(13), Ui.px(13), Ui.px(13), Ui.px(13));
            x.setContentDescription("Remove " + i.name);
            Ui.pressable(x, -1);
            x.setOnClickListener(v -> new AlertDialog.Builder(act, Ui.DIALOG)
                    .setMessage("Remove \"" + i.name + "\" from this list? The playlist in Spotify stays the same.")
                    .setPositiveButton("Remove", (d, w) -> {
                        Playlists.remove(act, i.uri);
                        refresh();
                    })
                    .setNegativeButton("Cancel", null).show());
        }
    }

    // --- Daftar playlist ---

    private void paste() {
        ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData cd = cm == null ? null : cm.getPrimaryClip();
        CharSequence t = cd == null || cd.getItemCount() == 0 ? null : cd.getItemAt(0).coerceToText(act);
        add(t == null ? "" : t.toString());
    }

    /** Tautan dari papan klip atau dari menu Bagikan Spotify. */
    void add(final String text) {
        new Thread(() -> {
            String u = null;
            boolean offline = false;
            try {
                u = SpotifyLink.resolve(text);
            } catch (IOException e) {
                offline = true;
            }
            final String uri = u, name = u == null ? null : SpotifyLink.title(u);
            final boolean off = offline;
            h.post(() -> {
                if (act.isFinishing() || act.isDestroyed()) return;
                if (uri != null) askName(uri, name);
                else toast(off ? "This short link needs internet" : "No Spotify playlist link copied yet");
            });
        }, "spotify-link").start();
    }

    private void askName(String uri, String name) {
        EditText e = new EditText(act);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setSingleLine(true);
        e.setHint("Playlist name");
        if (name != null) e.setText(name);
        new AlertDialog.Builder(act, Ui.DIALOG).setTitle("Playlist name").setView(e)
                .setPositiveButton("Save", (d, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty()) {
                        toast("Enter a name first");
                        return;
                    }
                    Playlists.put(act, new Playlists.Item(n, uri));
                    selected = uri;
                    refresh();
                })
                .setNegativeButton("Cancel", null).show();
    }

    // --- Tes putar ---

    private void play(final int way) {
        Playlists.Item p = null;
        for (Playlists.Item i : Playlists.list(act)) if (i.uri.equals(selected)) p = i;
        if (busy) return;
        if (p == null) {
            toast("Choose a playlist first");
            return;
        }
        if (!Media.allowed(act)) {
            toast("Allow notification access in Settings first");
            return;
        }
        final Playlists.Item it = p;
        busy = true;
        net.setText("Trying…");
        // Dijeda dulu, supaya "sedang memutar" sesudahnya pasti hasil perintah ini.
        MediaController m = Media.get(act).session(SPOTIFY);
        final String before = Media.titleOf(m);
        if (m != null && Media.isPlaying(m)) m.getTransportControls().pause();
        h.postDelayed(() -> {
            String err = send(way, it);
            if (err != null) finish(way, it, err);
            else watch(way, it, before, SystemClock.elapsedRealtime());
        }, 1500);
    }

    /** null = perintah terkirim. */
    private String send(int way, Playlists.Item p) {
        try {
            if (way == SESSION) {
                MediaController m = Media.get(act).session(SPOTIFY);
                if (m == null) return "FAILED, Spotify is not running";
                m.getTransportControls().playFromUri(Uri.parse(p.uri), null);
                return null;
            }
            Intent i;
            if (way == LINK) {
                i = new Intent(Intent.ACTION_VIEW, Uri.parse(p.uri + ":play"));
                i.putExtra(Intent.EXTRA_REFERRER, Uri.parse("android-app://" + act.getPackageName()));
            } else {
                i = new Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH");
                i.putExtra("android.intent.extra.focus", "vnd.android.cursor.item/playlist");
                i.putExtra("android.intent.extra.playlist", p.name);
                i.putExtra(SearchManager.QUERY, p.name);
            }
            act.startActivity(i.setPackage(SPOTIFY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return null;
        } catch (RuntimeException e) {
            return "FAILED, Spotify refused (" + e.getClass().getSimpleName() + ")";
        }
    }

    private void watch(int way, Playlists.Item p, String before, long start) {
        MediaController m = Media.get(act).session(SPOTIFY);
        long t = SystemClock.elapsedRealtime() - start;
        // Beri waktu metadata lagu baru menyusul status putar.
        if (m != null && Media.isPlaying(m) && t > 2000) {
            String now = Media.titleOf(m);
            CharSequence q = m.getQueueTitle();
            finish(way, p, "PLAYING \"" + now + "\"" + (TextUtils.isEmpty(q) ? "" : " from \"" + q + "\"")
                    + (TextUtils.equals(now, before) ? " (same song as before)" : ""));
        } else if (t > TIMEOUT) {
            finish(way, p, "FAILED, not playing within " + TIMEOUT / 1000 + " seconds");
        } else {
            h.postDelayed(() -> watch(way, p, before, start), 500);
        }
    }

    private void finish(int way, Playlists.Item p, String result) {
        busy = false;
        report((online() ? "online" : "OFFLINE") + " · " + WAYS[way] + " · " + p.name + ": " + result);
    }

    private void report(String s) {
        String old = act.getSharedPreferences("lab", Context.MODE_PRIVATE).getString("log", "");
        String[] keep = (new SimpleDateFormat("HH:mm", Locale.US).format(new Date()) + " " + s + (old.isEmpty() ? "" : "\n" + old)).split("\n");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < keep.length && i < MAX_LINES; i++) b.append(i == 0 ? "" : "\n").append(keep[i]);
        saveLog(b.toString());
        refresh();
    }

    private void saveLog(String s) {
        act.getSharedPreferences("lab", Context.MODE_PRIVATE).edit().putString("log", s).apply();
    }

    // --- Tes mikrofon: rekaman hanya di memori ---

    void mic() {
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, HomeActivity.REQ_MIC);
            return;
        }
        if (busy) return;
        busy = true;
        net.setText("Speak now…");
        new Thread(() -> {
            short[] pcm = new short[RATE * REC_SEC];
            final String r = record(pcm);
            h.post(() -> {
                busy = false;
                report("Microphone: " + r);
            });
            if (!r.startsWith("GAGAL")) playback(pcm);
        }, "mic-test").start();
    }

    private static String record(short[] pcm) {
        AudioRecord rec = null;
        try {
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) return "FAILED, 16 kHz not supported";
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) return "FAILED, could not open";
            rec.startRecording();
            if (rec.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) return "FAILED, in use by another app";
            int n = 0;
            while (n < pcm.length) {
                int k = rec.read(pcm, n, Math.min(1600, pcm.length - n));
                if (k <= 0) return "FAILED to read (" + k + ")";
                n += k;
            }
            int peak = 0;
            double sum = 0;
            for (short v : pcm) {
                peak = Math.max(peak, Math.abs((int) v));
                sum += (double) v * v;
            }
            String lv = String.format(Locale.US, "peak %.1f%%, average %.2f%%", peak / 327.68, Math.sqrt(sum / pcm.length) / 327.68);
            return peak == 0 ? "FAILED, complete silence" : lv + (peak < 650 ? " (very quiet)" : " (sound detected)");
        } catch (RuntimeException e) {
            return "GAGAL (" + e.getClass().getSimpleName() + ")";
        } finally {
            if (rec != null) rec.release();
        }
    }

    private static void playback(short[] pcm) {
        AudioTrack t = null;
        try {
            t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    pcm.length * 2, AudioTrack.MODE_STATIC);
            t.write(pcm, 0, pcm.length);
            t.play();
            Thread.sleep(REC_SEC * 1000L + 300);
        } catch (InterruptedException | RuntimeException ignored) {
        } finally {
            if (t != null) t.release();
        }
    }

    // --- Info ---

    @SuppressWarnings("deprecation")
    private boolean online() {
        ConnectivityManager cm = (ConnectivityManager) act.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo n = cm == null ? null : cm.getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    private String device() {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
        String sp;
        try {
            sp = act.getPackageManager().getPackageInfo(SPOTIFY, 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            sp = "not installed";
        }
        return String.format(Locale.US, "%s · Android %s · RAM %.1f GB · %s × %d cores · %d×%d · Spotify %s", Build.MODEL,
                Build.VERSION.RELEASE, mi.totalMem / 1073741824.0, Build.SUPPORTED_ABIS[0],
                Runtime.getRuntime().availableProcessors(), getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels, sp);
    }

    private void toast(String s) {
        Toast.makeText(act, s, Toast.LENGTH_LONG).show();
    }
}
