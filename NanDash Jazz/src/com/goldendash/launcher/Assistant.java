package com.goldendash.launcher;

import android.app.Activity;
import android.content.Intent;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Menjalankan perintah suara. Semuanya di headunit; hanya nama tujuan yang diteruskan ke Google Maps. */
final class Assistant {
    private static final float TITLE = 0.5f, SURE = 0.72f, STEP = 0.15f;

    static final class Reply {
        final String text;
        /** Meninggalkan Home; dijalankan setelah jawabannya sempat terbaca, dan masih bisa dibatalkan. */
        final Runnable leave;
        final boolean ok;

        private Reply(String text, Runnable leave, boolean ok) {
            this.text = text;
            this.leave = leave;
            this.ok = ok;
        }
    }

    private final HomeActivity act;
    private final HomeScreen home;
    private final Handler h = new Handler(Looper.getMainLooper());

    Assistant(HomeActivity a, HomeScreen s) {
        act = a;
        home = s;
    }

    private static Reply ok(String s) {
        return new Reply(s, null, true);
    }

    private static Reply leave(String s, Runnable r) {
        return new Reply(s, r, true);
    }

    private static Reply no(String s) {
        return new Reply(s, null, false);
    }

    Reply run(String said) {
        Command c = Command.parse(said);
        switch (c.kind) {
            case CANCEL:
                return ok("Cancelled");
            case NEXT:
                return music("Next song", () -> Media.get(act).next());
            case PREV:
                return music("Previous song", () -> Media.get(act).prev());
            case PAUSE:
                return music("Paused", () -> Media.get(act).pause());
            case PLAY:
                if (!Media.allowed(act)) return no("Allow music access first");
                later(() -> {
                    Media m = Media.get(act);
                    if (!m.has()) SpotifyStart.play(act, busy -> { });
                    else if (!m.playing()) m.playPause();
                });
                return ok("Playing");
            case TITLE:
                return title(c.arg, TITLE);
            case LIKE:
                if (Media.get(act).likeAction() == null) return no("This player has no like button");
                Media.get(act).like();
                return ok("Done");
            case SONG: {
                Media m = Media.get(act);
                if (!m.has() || m.title() == null) return no("Nothing is playing");
                return ok(m.title() + (m.artist() == null ? "" : " by " + m.artist()));
            }
            case VOL_UP:
                return volume(home.volume.level() + STEP);
            case VOL_DOWN:
                return volume(home.volume.level() - STEP);
            case VOL_SET:
                return volume(c.value / 100f);
            case MUTE:
                return volume(0);
            case LIGHT_UP:
                return light(home.brightness.level() + 0.25f);
            case LIGHT_DOWN:
                return light(home.brightness.level() - 0.25f);
            case DARK:
                return leave("Dark mode", () -> act.changeTheme(Ui.DARK));
            case DAY:
                return leave("Light mode", () -> act.changeTheme(Ui.LIGHT));
            case TIME:
                return ok("It's " + new SimpleDateFormat(Ui.clock24(act) ? "HH:mm" : "h:mm a", Locale.US).format(new Date()));
            case DATE:
                return ok(new SimpleDateFormat("EEEE, d MMMM", Locale.US).format(new Date()));
            case WEATHER: {
                if (Weather.temp == Weather.NO_TEMP) return no("No weather data yet");
                String r = Weather.rainHint(act), d = Weather.desc();
                return ok(Weather.temp + "°" + (d == null ? "" : ", " + d.toLowerCase(Locale.US)) + (r.isEmpty() ? "" : ". " + r));
            }
            case BALANCE:
                return leave("Opening card balance", () -> Sidebar.Balance.open(act));
            case NAVIGATE:
                return navigate(c.arg);
            case HOME:
                return leave("Home", () -> act.go(Sidebar.HOME));
            case APPS:
                return leave("Opening apps", () -> act.go(Sidebar.APPS));
            case SETTINGS:
                return leave("Opening settings", () -> act.go(Sidebar.SETTINGS));
            case OPEN:
                return open(c.arg, 0.6f);
            default:
                if (c.arg.isEmpty()) return no("I didn't hear anything");
                Reply r = title(c.arg, SURE);
                if (!r.ok) r = open(c.arg, 0.8f);
                return r.ok ? r : no("Sorry, I didn't get that");
        }
    }

    /** Pemutar baru boleh diperintah setelah fokus suaranya kembali, kalau tidak perintahnya tertimpa. */
    private void later(Runnable r) {
        h.postDelayed(r, 350);
    }

    private Reply music(String done, Runnable r) {
        if (!Media.allowed(act)) return no("Allow music access first");
        if (!Media.get(act).has()) return no("Nothing is playing");
        later(r);
        return ok(done);
    }

    /** Spotify offline tidak bisa mencari lagu; yang bisa hanya melompat ke lagu yang ada di antreannya. */
    private Reply title(String want, float least) {
        final MediaController m = Media.get(act).session(SpotifyStart.PKG);
        List<MediaSession.QueueItem> q = m == null ? null : m.getQueue();
        if (q == null || q.isEmpty()) return no("Start a playlist in Spotify first");
        List<String> names = new ArrayList<>();
        for (MediaSession.QueueItem i : q) {
            CharSequence t = i.getDescription().getTitle();
            names.add(t == null ? "" : Sound.plain(t.toString()));
        }
        Sound.Hit x = Sound.best(want, names);
        if (x.index < 0 || x.score < least) return no("“" + want + "” isn't in the current queue");
        final long id = q.get(x.index).getQueueId();
        later(() -> m.getTransportControls().skipToQueueItem(id));
        return ok("Playing " + names.get(x.index));
    }

    private Reply volume(float v) {
        float k = Math.max(0, Math.min(1, v));
        home.volume.move(k);
        return ok(k == 0 ? "Muted" : "Volume " + Math.round(k * 100) + "%");
    }

    private Reply light(float v) {
        float k = Math.max(0.05f, Math.min(1, v));
        home.brightness.move(k);
        return ok("Brightness " + Math.round(k * 100) + "%");
    }

    private Reply navigate(String to) {
        final Apps.App maps = Apps.get(act).find(Sidebar.MAPS);
        if (maps == null) return no("Google Maps or Waze is not installed");
        final Uri u = Uri.parse(maps.pkg().equals(Sidebar.MAPS[0]) ? "google.navigation:q=" + Uri.encode(to)
                : "https://waze.com/ul?q=" + Uri.encode(to) + "&navigate=yes");
        return leave("Navigating to " + to, () -> Ui.start(act, new Intent(Intent.ACTION_VIEW, u).setPackage(maps.pkg())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    }

    private Reply open(String name, float least) {
        Apps apps = Apps.get(act);
        Apps.App a = name.equals("maps") ? apps.find(Sidebar.MAPS) : name.equals("spotify") ? apps.find(SpotifyStart.PKG) : null;
        if (a == null && name.length() > 2) a = apps.findLabel(name);
        if (a == null) {
            List<String> l = new ArrayList<>();
            for (Apps.App x : apps.all()) l.add(x.label);
            Sound.Hit x = Sound.best(name, l);
            if (x.index >= 0 && x.score >= least) a = apps.all().get(x.index);
        }
        if (a == null) return no("No app called “" + name + "”");
        final Apps.App go = a;
        return leave("Opening " + a.label, () -> Apps.get(act).launch(act, go));
    }
}
