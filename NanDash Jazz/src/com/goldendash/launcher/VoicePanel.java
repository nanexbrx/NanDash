package com.goldendash.launcher;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Panel asisten di atas kartu lagu: mendengarkan, teks yang terdengar, lalu jawabannya. Menutup sendiri. */
final class VoicePanel extends FrameLayout implements Voice.Listener {
    private static final int W1 = 0xFFFFFFFF, W2 = 0xB8FFFFFF;
    private static final long READ = 1300, STAY = 3500;
    private static final String HINT = "Try “lagu berikutnya”, “cek saldo” or “navigasi ke Simpang Lima”";

    private final HomeActivity act;
    private final Voice voice;
    private final Assistant brain;
    private final TextView state, said, hint;
    private final Pulse pulse;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable close = this::close;

    VoicePanel(HomeActivity a, HomeScreen home) {
        super(a);
        act = a;
        voice = new Voice(a, this);
        brain = new Assistant(a, home);
        setBackground(new Panel(32, 0xFF34373D, 0xFF17181B, Ui.DOCK_RIM));
        Ui.clip(this, 32);
        setClickable(true);
        state = Ui.add(this, Ui.text(a, 28, Ui.medium, W2), 28, 32, 360, 40);
        ImageView x = Ui.add(this, Ui.icon(a, R.drawable.ic_close, W1), 410, 12, 84, 84);
        int p = Ui.px(24);
        x.setPadding(p, p, p, p);
        x.setContentDescription("Close assistant");
        Ui.pressable(x, -1);
        x.setOnClickListener(v -> close());
        said = Ui.add(this, Ui.text(a, 38, Ui.bold, W1), 28, 104, 452, 200);
        said.setSingleLine(false);
        said.setMaxLines(4);
        hint = Ui.add(this, Ui.text(a, 24, Ui.medium, W2), 28, 324, 330, 100);
        hint.setSingleLine(false);
        hint.setMaxLines(3);
        pulse = Ui.add(this, new Pulse(a), 370, 318, 134, 134);
        ImageView mic = Ui.add(this, Ui.icon(a, R.drawable.ic_mic, Ui.ON_ACCENT), 390, 338, 94, 94);
        p = Ui.px(20);
        mic.setPadding(p, p, p, p);
        mic.setBackground(Ui.accent(-1));
        mic.setContentDescription("Speak");
        Ui.pressable(mic, -1);
        mic.setOnClickListener(v -> {
            if (voice.active()) {
                state.setText("One moment");
                voice.finish();
            } else {
                open();
            }
        });
        setVisibility(GONE);
    }

    void open() {
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            act.askMic();
            return;
        }
        h.removeCallbacksAndMessages(null);
        setVisibility(VISIBLE);
        state.setText("Listening");
        said.setText("");
        hint.setText(HINT);
        voice.start();
    }

    void close() {
        h.removeCallbacksAndMessages(null);
        voice.cancel();
        pulse.set(0);
        setVisibility(GONE);
    }

    @Override public void onLevel(int percent) {
        pulse.set(percent);
    }

    @Override public void onText(String s) {
        said.setText(s);
        hint.setText("");
    }

    @Override public void onDone(String s) {
        pulse.set(0);
        Assistant.Reply r = brain.run(s);
        state.setText(s.isEmpty() ? "" : "“" + s + "”");
        said.setText(r.text);
        hint.setText(r.ok ? "" : HINT);
        if (r.leave != null) {
            h.postDelayed(() -> {
                close();
                r.leave.run();
            }, READ);
        } else {
            h.postDelayed(close, r.ok ? STAY : STAY * 2);
        }
    }

    @Override public void onFailed(String why) {
        pulse.set(0);
        state.setText("");
        said.setText(why);
        hint.setText("");
        h.postDelayed(close, STAY * 2);
    }

    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        // Pindah layar atau aplikasi: jangan terus mendengarkan.
        if (!v && getVisibility() == VISIBLE) close();
    }

    @Override protected void onDetachedFromWindow() {
        h.removeCallbacksAndMessages(null);
        voice.destroy();
        super.onDetachedFromWindow();
    }

    /** Lingkaran di belakang tombol mic yang membesar mengikuti kerasnya suara. */
    private static final class Pulse extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float level;

        Pulse(HomeActivity a) {
            super(a);
            p.setColor(0x38FFFFFF);
        }

        void set(int percent) {
            level = percent == 0 ? 0 : level * 0.5f + percent / 200f;
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            float m = getWidth() / 2f;
            c.drawCircle(m, m, m * (0.72f + 0.28f * Math.min(1, level)), p);
        }
    }
}
