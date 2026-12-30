package com.goldendash.launcher;

import android.app.Service;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.Process;
import android.os.RemoteException;

import com.k2fsa.sherpa.onnx.EndpointConfig;
import com.k2fsa.sherpa.onnx.EndpointRule;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Pengenal suara offline (sherpa-onnx, model Indonesia) di proses sendiri: bila mesinnya mati, Home tetap hidup.
 * Suara hanya lewat memori, tidak pernah disimpan atau dikirim. Merekam dimulai seketika, juga saat model masih dimuat.
 */
public final class VoiceService extends Service {
    static final int START = 1, FINISH = 2, CANCEL = 3;
    static final int LEVEL = 10, TEXT = 11, DONE = 12, FAILED = 13, LOADED = 14;
    private static final int RATE = 16_000, CHUNK = 1600;
    private static final long MAX_MS = 10_000, SILENT_MS = 6_000;

    private static final class Session {
        final LinkedBlockingQueue<float[]> sound = new LinkedBlockingQueue<>();
        volatile boolean stop, cancel;
        /** Rekaman sudah selesai; tidak ada potongan suara lagi. */
        volatile boolean ended;
        int id;
        Messenger to;
    }

    private final Object lock = new Object();
    private OnlineRecognizer engine;
    private Session now;

    private final Messenger in = new Messenger(new Handler(Looper.getMainLooper()) {
        @Override public void handleMessage(Message m) {
            if (m.what == START) {
                if (now != null) now.stop = now.cancel = true;
                final Session s = new Session();
                s.id = m.arg1;
                s.to = m.replyTo;
                now = s;
                new Thread(() -> record(s), "voice-mic").start();
                new Thread(() -> listen(s), "voice-text").start();
            } else if (now != null && now.id == m.arg1) {
                if (m.what == CANCEL) now.cancel = true;
                now.stop = true;
            }
        }
    });

    @Override public IBinder onBind(Intent i) {
        return in.getBinder();
    }

    @Override public void onDestroy() {
        super.onDestroy();
        // Memori model (±150 MB) dikembalikan sekarang juga.
        Process.killProcess(Process.myPid());
    }

    private static void send(Session s, int what, int value, String text) {
        if (s.cancel) return;
        Message m = Message.obtain(null, what, s.id, value);
        Bundle b = new Bundle();
        b.putString("text", text);
        m.setData(b);
        try {
            s.to.send(m);
        } catch (RemoteException e) {
            s.stop = s.cancel = true;
        }
    }

    private static void fail(Session s, String why) {
        send(s, FAILED, 0, why);
        s.stop = s.cancel = true;
    }

    // --- Mikrofon ---

    private static AudioRecord open() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return null;
        for (int src : new int[] {MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
            AudioRecord r = null;
            try {
                r = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, RATE * 2));
                if (r.getState() == AudioRecord.STATE_INITIALIZED) {
                    r.startRecording();
                    if (r.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) return r;
                }
            } catch (RuntimeException ignored) { }
            if (r != null) r.release();
        }
        return null;
    }

    private void record(Session s) {
        AudioRecord r = open();
        if (r == null) {
            fail(s, "The microphone is in use by another app");
            s.ended = true;
            return;
        }
        try {
            short[] b = new short[CHUNK];
            int peak = 0;
            for (long total = 0; !s.stop && total < MAX_MS * RATE / 1000; ) {
                int n = r.read(b, 0, b.length);
                if (n <= 0) {
                    fail(s, "The microphone stopped");
                    return;
                }
                total += n;
                float[] f = new float[n];
                double sum = 0;
                for (int i = 0; i < n; i++) {
                    f[i] = b[i] / 32768f;
                    sum += f[i] * f[i];
                    peak = Math.max(peak, Math.abs((int) b[i]));
                }
                s.sound.add(f);
                send(s, LEVEL, (int) Math.min(100, Math.sqrt(sum / n) * 600), null);
                if (peak == 0 && total > 2 * RATE) {
                    fail(s, "The microphone gives no sound");
                    return;
                }
            }
        } catch (RuntimeException e) {
            fail(s, "The microphone stopped");
        } finally {
            r.release();
            s.ended = true;
        }
    }

    // --- Pengenalan ---

    private OnlineRecognizer engine() {
        if (engine != null) return engine;
        OnlineModelConfig m = new OnlineModelConfig();
        m.getTransducer().setEncoder("voice/encoder.onnx");
        m.getTransducer().setDecoder("voice/decoder.onnx");
        m.getTransducer().setJoiner("voice/joiner.onnx");
        m.setTokens("voice/tokens.txt");
        // Satu inti disisakan untuk peta dan sentuhan.
        m.setNumThreads(Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() - 1)));
        m.setModelType("zipformer2");
        OnlineRecognizerConfig c = new OnlineRecognizerConfig();
        c.setModelConfig(m);
        c.setDecodingMethod("greedy_search");
        c.setEnableEndpoint(true);
        c.setEndpointConfig(new EndpointConfig(new EndpointRule(false, SILENT_MS / 1000f, 0),
                new EndpointRule(true, 1.0f, 0), new EndpointRule(false, 0, MAX_MS / 1000f)));
        return engine = new OnlineRecognizer(getAssets(), c);
    }

    private void listen(Session s) {
        // Satu ucapan pada satu waktu; yang lama sudah dibatalkan dan segera selesai.
        synchronized (lock) {
            OnlineStream st = null;
            try {
                OnlineRecognizer e = engine();
                send(s, LOADED, 0, null);
                st = e.createStream("");
                // Tanpa jeda awal, suku kata pertama kadang tertulis salah.
                st.acceptWaveform(new float[RATE * 3 / 10], RATE);
                String said = "";
                boolean last = false;
                while (!s.cancel && !last) {
                    float[] f = s.sound.poll(50, TimeUnit.MILLISECONDS);
                    if (f != null) {
                        st.acceptWaveform(f, RATE);
                    } else if (s.ended && s.sound.isEmpty()) {
                        st.acceptWaveform(new float[RATE * 8 / 10], RATE);
                        st.inputFinished();
                        last = true;
                    }
                    while (!s.cancel && e.isReady(st)) e.decode(st);
                    String t = e.getResult(st).getText().trim();
                    if (!t.equals(said)) {
                        said = t;
                        send(s, TEXT, 0, t);
                    }
                    if (!last && e.isEndpoint(st)) {
                        s.stop = true;
                        last = true;
                    }
                }
                send(s, DONE, 0, said);
            } catch (InterruptedException ignored) {
            } catch (RuntimeException | OutOfMemoryError | LinkageError e) {
                android.util.Log.w("GoldenDash", "suara", e);
                fail(s, "Voice recognition does not work on this head unit");
            } finally {
                s.stop = true;
                if (st != null) st.release();
            }
        }
    }
}
