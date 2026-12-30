package com.goldendash.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.Toast;

/** Geseran Volume dan Kecerahan. Nilainya ikut berubah bila diatur dari tempat lain (tombol fisik, sistem). */
final class SliderCard extends FrameLayout {
    /** Sumber nilai 0..1 yang diatur slider. */
    interface Source {
        float get();

        void set(float v);

        void release();

        void watch(Runnable changed);

        void unwatch();
    }

    private final Source src;
    private final Pill pill;
    private final ImageView glyph;
    private final Runnable changed = this::pull;
    private boolean white;

    SliderCard(Context c, int icon, String label, Source source) {
        super(c);
        src = source;
        setContentDescription(label);
        pill = new Pill(c);
        addView(pill, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        Ui.clip(this, 30);
        setForeground(new Panel(30, 0, 0, Ui.RIM));
        glyph = Ui.add(this, Ui.icon(c, icon, Ui.ON_ACCENT), 16, 184, 44, 44);
        pill.listener = new Pill.Listener() {
            @Override public void onChange(float v) {
                tint(v);
                src.set(v);
            }

            @Override public void onRelease() {
                src.release();
            }
        };
        pull();
    }

    float level() {
        return Math.max(0f, Math.min(1f, src.get()));
    }

    /** Diatur dari luar (perintah suara), sama seperti digeser lalu dilepas. */
    void move(float v) {
        pill.set(v);
        tint(v);
        src.set(v);
        src.release();
    }

    private void pull() {
        if (pill.dragging) return;
        float v = Math.max(0f, Math.min(1f, src.get()));
        pill.set(v);
        tint(v);
    }

    /** Isian rendah tidak mencapai ikon: ikonnya putih di atas jalur gelap. */
    private void tint(float v) {
        boolean low = v < 0.2f;
        if (low == white) return;
        white = low;
        glyph.setImageTintList(ColorStateList.valueOf(low ? Ui.WHITE : Ui.ON_ACCENT));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        src.watch(changed);
        pull();
    }

    @Override protected void onDetachedFromWindow() {
        src.unwatch();
        super.onDetachedFromWindow();
    }

    /** Volume asli di headunit NWD: nilai knob yang disimpan MCU (aplikasi biasa hanya bisa membacanya). */
    static final String MCU_VOLUME = "mcu_system_volume";
    private static final String MCU_MAX = "mcu_max_volume";
    /** Permintaan ubah volume yang disediakan firmware NWD, dengan tingkat yang diminta. */
    private static final String REQUEST = "com.nwd.action.ACTION_REQUEST_SET_SYSTEM_VOLUME", LEVEL = "extra_volume";
    private static boolean turning;

    /** Volume sedang bergerak menuju nilai yang diminta. */
    static boolean turning() {
        return turning;
    }

    /** Sedang menelepon lewat Bluetooth: volume yang terdengar saat itu milik telepon, bukan yang diatur di sini. */
    static boolean inCall(Context c) {
        int s = Settings.System.getInt(c.getContentResolver(), "key_bt_state", 0);
        return s >= 3 && s <= 5;
    }

    private static int mcuMax(ContentResolver cr, int now) {
        return VolumeSteps.max(Settings.System.getInt(cr, MCU_MAX, 0), now);
    }

    /** Posisi volume sekarang, 0 sampai 1, dari knob MCU atau dari Android bila tidak ada. */
    static float volumeNow(Context c) {
        int v = Settings.System.getInt(c.getContentResolver(), MCU_VOLUME, -1);
        if (v >= 0) return v / (float) mcuMax(c.getContentResolver(), v);
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max <= 0 ? 0 : am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) max;
    }

    /**
     * Volume. Di Android biasa: volume media (STREAM_MUSIC) diatur langsung. Di headunit NWD volume Android dikunci di
     * maksimum dan volume asli ada di MCU ({@link #MCU_VOLUME}); tombol volume dan AudioManager diabaikan firmware, jadi
     * slider mengirim {@link #REQUEST} setingkat demi setingkat, dan yang berikutnya begitu MCU menyimpan nilai barunya.
     */
    static SliderCard volume(final Context c) {
        final AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        final ContentResolver cr = c.getContentResolver();
        final Handler h = new Handler(Looper.getMainLooper());
        final int st = AudioManager.STREAM_MUSIC;
        return new SliderCard(c, R.drawable.ic_volume, "Volume", new Source() {
            private final VolumeSteps steps = new VolumeSteps();
            private BroadcastReceiver rx;
            private ContentObserver obs;
            private Runnable onChange;
            private boolean warned;

            private final Runnable go = () -> pump(false), late = () -> pump(true);

            private int mcu() {
                return Settings.System.getInt(cr, MCU_VOLUME, -1);
            }

            @Override public float get() {
                int v = mcu();
                // Selama bergerak slider tetap di tujuannya, tidak mundur lalu menyusul.
                if (v >= 0) return (steps.busy() ? steps.target() : v) / (float) mcuMax(cr, v);
                int max = am.getStreamMaxVolume(st);
                return max <= 0 ? 0 : am.getStreamVolume(st) / (float) max;
            }

            @Override public void set(float v) {
                int now = mcu();
                if (now < 0) {
                    int idx = Math.round(v * am.getStreamMaxVolume(st));
                    if (idx != am.getStreamVolume(st)) am.setStreamVolume(st, idx, 0);
                    return;
                }
                if (inCall(c)) return;
                steps.aim(Math.round(v * mcuMax(cr, now)));
                turning = true;
                pump(false);
            }

            private void pump(boolean late) {
                if (!steps.busy()) return;
                int level = steps.next(mcu(), late);
                if (level != VolumeSteps.NONE) {
                    c.sendBroadcast(new Intent(REQUEST).putExtra(LEVEL, level));
                    h.removeCallbacks(this.late);
                    h.postDelayed(this.late, 250);
                } else if (!steps.busy()) {
                    h.removeCallbacks(this.late);
                    turning = false;
                    if (steps.failed) warn();
                    if (onChange != null) onChange.run();
                }
            }

            private void warn() {
                if (warned) return;
                warned = true;
                Toast.makeText(c, "NanDash cannot change the volume on this head unit yet. Use the knob or steering wheel buttons.",
                        Toast.LENGTH_LONG).show();
            }

            @Override public void release() {
                // Tidak ada yang bergerak (sedang menelepon): slider kembali ke volume sebenarnya.
                if (!steps.busy() && onChange != null) h.post(onChange);
            }

            @Override public void watch(final Runnable changed) {
                onChange = changed;
                rx = new BroadcastReceiver() {
                    @Override public void onReceive(Context ctx, Intent i) {
                        changed.run();
                    }
                };
                // Siaran tersembunyi tapi dipakai luas; dikirim tiap volume berubah, termasuk dari tombol setir.
                IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
                f.addAction("com.nwd.action.VOLUME_CHANGED");
                c.registerReceiver(rx, f);
                // Knob NWD: nilai MCU berubah tanpa siaran volume Android.
                obs = new ContentObserver(h) {
                    @Override public void onChange(boolean self) {
                        changed.run();
                        if (!steps.busy()) return;
                        // Naik diberi jeda supaya suara tidak melonjak; turun secepat jawabannya.
                        h.removeCallbacks(go);
                        h.postDelayed(go, steps.target() > mcu() ? 30 : 0);
                    }
                };
                cr.registerContentObserver(Settings.System.getUriFor(MCU_VOLUME), false, obs);
            }

            @Override public void unwatch() {
                if (rx != null) c.unregisterReceiver(rx);
                if (obs != null) cr.unregisterContentObserver(obs);
                rx = null;
                obs = null;
                h.removeCallbacks(go);
                h.removeCallbacks(late);
                steps.stop();
                turning = false;
            }
        });
    }

    /**
     * Kecerahan sistem butuh izin "Ubah setelan sistem" (./build.sh install memberikannya lewat ADB). Tanpa izin itu
     * slider tetap bekerja, tapi hanya untuk jendela home, dan pengguna diarahkan sekali ke layar izinnya.
     */
    static SliderCard brightness(final Activity a) {
        final ContentResolver cr = a.getContentResolver();
        return new SliderCard(a, R.drawable.ic_brightness, "Brightness", new Source() {
            private ContentObserver obs;
            private boolean asked;

            @Override public float get() {
                return Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f;
            }

            @Override public void set(float v) {
                int val = Math.max(5, Math.round(v * 255));
                if (Settings.System.canWrite(a)) {
                    try {
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                        Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, val);
                    } catch (RuntimeException ignored) { }
                    window(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
                } else {
                    window(val / 255f);
                }
            }

            private void window(float b) {
                WindowManager.LayoutParams lp = a.getWindow().getAttributes();
                if (lp.screenBrightness == b) return;
                lp.screenBrightness = b;
                a.getWindow().setAttributes(lp);
            }

            @Override public void release() {
                if (Settings.System.canWrite(a) || asked) return;
                asked = true;
                Toast.makeText(a, "Allow \"Modify system settings\" so brightness applies in every app",
                        Toast.LENGTH_LONG).show();
                Ui.start(a, new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + a.getPackageName())));
            }

            @Override public void watch(final Runnable changed) {
                obs = new ContentObserver(new Handler(Looper.getMainLooper())) {
                    @Override public void onChange(boolean self) {
                        changed.run();
                    }
                };
                cr.registerContentObserver(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS), false, obs);
            }

            @Override public void unwatch() {
                if (obs != null) cr.unregisterContentObserver(obs);
                obs = null;
            }
        });
    }

    /** Geseran tegak setinggi kartu. Digeser relatif dari nilai sekarang; ketukan langsung ke titik itu. */
    static final class Pill extends View {
        interface Listener {
            void onChange(float v);

            void onRelease();
        }

        Listener listener;
        boolean dragging;
        private float value, downY, downValue;
        private boolean moved;
        private final Paint track = new Paint(), fill = new Paint();

        Pill(Context c) {
            super(c);
            track.setColor(Ui.SLOT);
        }

        void set(float v) {
            if (dragging || v == value) return;
            value = v;
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            fill.setShader(new LinearGradient(0, 0, w, h * 0.2f, Ui.dark ? 0xFFCFD2D6 : 0xFFD9DCE0,
                    Ui.dark ? 0xFFA4A9B0 : 0xFFC0C4CA, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawRect(0, 0, w, h, track);
            c.drawRect(0, h * (1 - value), w, h, fill);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float h = Math.max(1, getHeight());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = true;
                    moved = false;
                    downY = e.getY();
                    downValue = value;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float d = (downY - e.getY()) / h;
                    if (Math.abs(d) > 0.02f) moved = true;
                    if (moved) update(downValue + d);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!moved && e.getActionMasked() == MotionEvent.ACTION_UP) update(1 - e.getY() / h);
                    dragging = false;
                    if (listener != null) listener.onRelease();
                    return true;
                default:
                    return super.onTouchEvent(e);
            }
        }

        private void update(float v) {
            v = Math.max(0f, Math.min(1f, v));
            if (v == value) return;
            value = v;
            invalidate();
            if (listener != null) listener.onChange(v);
        }
    }
}
