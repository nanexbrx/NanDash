package com.goldendash.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;

/** Penghubung Home ke {@link VoiceService}. Musik dijeda selama mendengarkan, lalu lanjut sendiri. */
final class Voice {
    interface Listener {
        void onLevel(int percent);

        void onText(String s);

        void onDone(String s);

        void onFailed(String why);
    }

    /** Setelah lama tidak dipakai, proses suara ditutup supaya memorinya kembali. */
    private static final long KEEP = 5 * 60_000L, HANG = 45_000L;

    private final Activity act;
    private final Listener out;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final AudioManager.OnAudioFocusChangeListener focus = f -> { };
    private final Runnable close = this::unbind;
    private final Runnable hang = () -> stopped("Voice recognition took too long", true);
    private Messenger to;
    private boolean bound, active, held;
    private int id;

    private final Messenger from = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message m) {
            if (!active || m.arg1 != id) return;
            String s = m.getData().getString("text");
            if (m.what == VoiceService.LEVEL) out.onLevel(m.arg2);
            else if (m.what == VoiceService.TEXT) out.onText(s);
            else if (m.what == VoiceService.FAILED) stopped(s, false);
            else if (m.what == VoiceService.DONE) {
                end();
                out.onDone(s == null ? "" : s);
            }
        }
    });

    private final ServiceConnection link = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            to = new Messenger(b);
            if (active) send(VoiceService.START);
        }

        @Override public void onServiceDisconnected(ComponentName n) {
            to = null;
            if (active) stopped("Voice recognition stopped. Try again.", true);
        }
    };

    Voice(Activity a, Listener l) {
        act = a;
        out = l;
    }

    boolean active() {
        return active;
    }

    void start() {
        if (active) return;
        active = true;
        id++;
        h.removeCallbacks(close);
        h.postDelayed(hang, HANG);
        AudioManager am = (AudioManager) act.getSystemService(Context.AUDIO_SERVICE);
        held = am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (to != null) {
            send(VoiceService.START);
        } else if (!bound) {
            bound = act.bindService(new Intent(act, VoiceService.class), link, Context.BIND_AUTO_CREATE);
            if (!bound) stopped("Voice recognition does not work on this head unit", true);
        }
    }

    /** Selesai bicara: olah yang sudah terdengar tanpa menunggu hening. */
    void finish() {
        if (active) send(VoiceService.FINISH);
    }

    void cancel() {
        if (!active) return;
        send(VoiceService.CANCEL);
        end();
    }

    private void send(int what) {
        if (to == null) return;
        Message m = Message.obtain(null, what, id, 0);
        m.replyTo = from;
        try {
            to.send(m);
        } catch (RemoteException e) {
            stopped("Voice recognition stopped. Try again.", true);
        }
    }

    private void stopped(String why, boolean restart) {
        if (!active) return;
        end();
        if (restart) unbind();
        out.onFailed(why);
    }

    private void end() {
        active = false;
        h.removeCallbacks(hang);
        h.removeCallbacks(close);
        h.postDelayed(close, KEEP);
        if (held) ((AudioManager) act.getSystemService(Context.AUDIO_SERVICE)).abandonAudioFocus(focus);
        held = false;
    }

    private void unbind() {
        to = null;
        if (bound) act.unbindService(link);
        bound = false;
    }

    void destroy() {
        cancel();
        h.removeCallbacksAndMessages(null);
        unbind();
    }
}
