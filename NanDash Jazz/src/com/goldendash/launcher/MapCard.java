package com.goldendash.launcher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.location.Location;
import android.media.session.MediaController;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Kartu peta: peta 3D di posisi mobil, peta datar dengan petunjuk belokan saat navigasi aktif, atau tempat jendela
 * video kecil (selama itu petanya disembunyikan dan berhenti digambar). Ketuk untuk membuka Google Maps.
 */
final class MapCard extends FrameLayout implements Loc.Listener, Nav.Listener, CityTiles.Listener, CityView.Fail {
    private final FrameLayout mapBox, turnBox, video;
    private final LinearLayout badge;
    private final View marker;
    private final ImageView turnIcon;
    private final TextView turnBig, turnSmall, wait, attr, speed, unit, place, videoHint, vSpeed, vTop, vPlace;
    private final Handler h = new Handler(Looper.getMainLooper());
    private CityView city;
    private String videoPkg;
    private boolean visible, glFailed;
    private int glTries;

    /** Gangguan sesaat di GPU: peta 3D dibuat ulang. */
    private final Runnable again = this::rebuild;
    private final Runnable videoSafe = () -> Health.pipTrying(getContext(), false);

    /** Fix GPS bisa berhenti datang (terowongan, basement): turunkan ke 0 tanpa menunggu fix baru. */
    private final Runnable stale = new Runnable() {
        @Override public void run() {
            showSpeed();
            if (visible) h.postDelayed(this, 2000);
        }
    };

    MapCard(Context c) {
        super(c);
        setBackground(Ui.card());
        Ui.clip(this, 32);
        mapBox = new FrameLayout(c);
        addView(mapBox, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        marker = Ui.add(this, new Marker(c), 268, 178, 84, 84);
        wait = Ui.add(this, Ui.text(c, 32, Ui.bold, Ui.TEXT), 26, 26, 568, 44);
        attr = Ui.add(this, Ui.text(c, 13, Ui.medium, Ui.TEXT2), 326, 416, 274, 18);
        attr.setGravity(Gravity.END);
        attr.setText(CityTiles.ATTRIBUTION);

        turnBox = Ui.add(this, new FrameLayout(c), 14, 14, 592, 104);
        turnBox.setBackground(Ui.over(26));
        turnIcon = Ui.add(turnBox, new ImageView(c), 14, 14, 76, 76);
        turnIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        turnIcon.setBackground(Ui.accent(17));
        int pad = Ui.px(10);
        turnIcon.setPadding(pad, pad, pad, pad);
        turnBig = Ui.add(turnBox, Ui.text(c, 46, Ui.bold, Ui.TEXT), 106, 4, 474, 56);
        turnSmall = Ui.add(turnBox, Ui.text(c, 28, Ui.medium, Ui.TEXT), 106, 60, 474, 38);

        // Lebarnya mengikuti nama kota atau waktu tiba.
        badge = new LinearLayout(c);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setBackground(Ui.over(26));
        badge.setPadding(Ui.px(18), 0, Ui.px(22), 0);
        speed = Ui.text(c, 70, Ui.bold, Ui.TEXT);
        speed.setLetterSpacing(-0.05f);
        badge.addView(speed);
        LinearLayout two = new LinearLayout(c);
        two.setOrientation(LinearLayout.VERTICAL);
        two.setPadding(Ui.px(14), 0, 0, 0);
        unit = Ui.text(c, 26, Ui.medium, Ui.TEXT2);
        unit.setText("km/h");
        place = Ui.text(c, 26, Ui.medium, Ui.TEXT);
        place.setMaxWidth(Ui.px(230));
        two.addView(unit);
        two.addView(place);
        badge.addView(two);
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Ui.px(96), Gravity.BOTTOM | Gravity.START);
        lp.leftMargin = lp.bottomMargin = Ui.px(14);
        addView(badge, lp);

        View touch = new View(c);
        touch.setContentDescription("Open Google Maps");
        // Tepi krom di atas peta.
        touch.setBackground(new Panel(32, 0, 0, Ui.RIM));
        Ui.pressable(touch, 32);
        touch.setOnClickListener(v -> openMaps());
        addView(touch, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        video = new FrameLayout(c);
        video.setBackground(Ui.card());
        video.setClickable(true);
        addView(video, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        videoHint = Ui.add(video, Ui.text(c, 26, Ui.medium, 0xFFC9CCD1), 10, 10, 600, 338);
        videoHint.setBackground(Ui.round(0xFF0C0C0E, 23));
        videoHint.setGravity(Gravity.CENTER);
        videoHint.setSingleLine(false);
        vSpeed = Ui.add(video, Ui.text(c, 60, Ui.bold, Ui.TEXT), 20, 353, 120, 82);
        vSpeed.setGravity(Gravity.CENTER_VERTICAL);
        vSpeed.setLetterSpacing(-0.05f);
        vTop = Ui.add(video, Ui.text(c, 24, Ui.medium, Ui.TEXT2), 144, 362, 250, 31);
        vPlace = Ui.add(video, Ui.text(c, 24, Ui.medium, Ui.TEXT), 144, 394, 250, 32);
        button(404, R.drawable.ic_map, "Map", v -> closeVideo());
        button(508, R.drawable.ic_full, "Full", v -> {
            Apps.App a = videoPkg == null ? null : Apps.get(c).find(videoPkg);
            if (a != null) Apps.get(c).launch(c, a);
        });
        video.setVisibility(GONE);
        rebuild();
        showNav();
        showSpeed();
    }

    private void button(float x, int icon, String label, OnClickListener click) {
        FrameLayout b = Ui.add(video, new FrameLayout(getContext()), x, 351, 102, 86);
        Ui.add(b, Ui.icon(getContext(), icon, Ui.TEXT), 31, 8, 40, 40);
        TextView t = Ui.add(b, Ui.text(getContext(), 24, Ui.medium, Ui.TEXT), 0, 50, 102, 32);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setText(label);
        Ui.pressable(b, 22);
        b.setOnClickListener(click);
    }

    // --- Jenis peta ---

    /** Peta GL bila lolos tes kelancaran dan tidak dimatikan; selain itu peta gambar biasa (LiveMap). */
    void rebuild() {
        mapBox.removeAllViews();
        city = null;
        h.removeCallbacks(again);
        Context c = getContext();
        String pref = Ui.mapPref(c);
        boolean flat = Ui.MAP_FLAT.equals(pref), forced = Ui.MAP_3D.equals(pref);
        float ms = Health.glMs(c), limit = forced ? 300 : flat ? Health.GL_OK * 2.5f : Health.GL_OK;
        if (!Health.lite() && !glFailed && Health.glTested(c) && ms <= limit) {
            city = new CityView(c, flat, this);
            mapBox.addView(city, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            city.setNav(Nav.active, Nav.primary, Nav.secondary);
            city.setLocation(Loc.get(c).last());
        } else {
            mapBox.addView(new LiveMap(c), new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        showWait();
    }

    @Override public void onMapFailed(String why) {
        Trail.add(getContext(), "peta 3D gagal: " + why);
        boolean heavy = why != null && why.startsWith("terlalu berat");
        if (!heavy && ++glTries <= 3) {
            mapBox.removeAllViews();
            city = null;
            showWait();
            h.postDelayed(again, 1500L * glTries);
            return;
        }
        // Hanya sampai aplikasi dibuka lagi: headunit yang sedang sibuk tidak boleh menghilangkan peta 3D selamanya.
        glFailed = true;
        rebuild();
        Toast.makeText(getContext(), "The 3D map is too heavy for this head unit, switched to the flat map", Toast.LENGTH_LONG).show();
    }

    /** Setelah tes diulang dari Setelan. */
    void retry() {
        glFailed = false;
        glTries = 0;
        rebuild();
    }

    // --- Video ---

    /**
     * Sediakan tempat video. Peta hanya disembunyikan, tidak dibongkar: membuang permukaan GPU tepat saat jendela video
     * muncul pernah membuat aplikasi crash di headunit, dan firmware lalu membuka Zlink.
     */
    void openVideo(String pkg) {
        int fails = Health.pipFails(getContext());
        if (pkg.equals(videoPkg)) {
            // Tiap kali tombol Home ditekan, Android membuat jendela baru di pojok layar.
            if (fails == 0) post(this::placeVideo);
            return;
        }
        if (fails > 1) return;
        Health.pipTrying(getContext(), true);
        h.removeCallbacks(videoSafe);
        h.postDelayed(videoSafe, 8000);
        videoPkg = pkg;
        mapBox.setVisibility(INVISIBLE);
        videoHint.setText("");
        video.setVisibility(VISIBLE);
        showNav();
        // Pernah crash saat jendelanya dipindahkan: cukup sediakan tempatnya.
        if (fails == 0) post(this::placeVideo);
        else videoHint.setText("Drag the video window here.\nNo video window? Tap Map.");
    }

    private void placeVideo() {
        if (videoPkg == null || videoHint.getWidth() == 0) return;
        int[] at = new int[2];
        videoHint.getLocationOnScreen(at);
        Rect r = new Rect(at[0], at[1], at[0] + videoHint.getWidth(), at[1] + videoHint.getHeight());
        Pip.place(getContext(), r, (pinned, moved) -> {
            if (videoPkg == null) return;
            if (pinned == 0) dropVideo();
            else if (!moved) videoHint.setText("Drag the video window here.\nNo video window? Tap Map.");
        });
    }

    /** Tutup tempat video tanpa menyentuh videonya. */
    void dropVideo() {
        if (videoPkg == null) return;
        videoPkg = null;
        video.setVisibility(GONE);
        mapBox.setVisibility(VISIBLE);
        showNav();
    }

    private void closeVideo() {
        MediaController m = videoPkg == null ? null : Media.get(getContext()).session(videoPkg);
        if (m != null) m.getTransportControls().pause();
        Pip.close(getContext());
        dropVideo();
    }

    // --- Isi ---

    private void showWait() {
        Loc l = Loc.get(getContext());
        CityMesh m = CityTiles.get(getContext()).mesh();
        String s = null;
        if (!Loc.allowed(getContext())) s = "Allow location in Settings";
        else if (l.last() == null) s = "Waiting for GPS";
        else if (city != null && (m == null || m.total == 0)) s = "No saved map for this area";
        boolean map = videoPkg == null;
        // Di peta datar GL penandanya digambar di sini; LiveMap menggambar penandanya sendiri.
        marker.setVisibility(map && city != null && l.last() != null
                && (Nav.active || Ui.MAP_FLAT.equals(Ui.mapPref(getContext()))) ? VISIBLE : GONE);
        badge.setVisibility(map && Ui.showSpeed(getContext()) ? VISIBLE : GONE);
        attr.setVisibility(map && city != null ? VISIBLE : GONE);
        wait.setVisibility(map && s != null && !Nav.active ? VISIBLE : GONE);
        if (s != null) wait.setText(s);
    }

    private void showSpeed() {
        Loc l = Loc.get(getContext());
        String v = l.last() == null ? "–" : String.valueOf(l.speedKmh());
        String p = l.last() == null ? "No GPS" : "";
        speed.setText(v);
        vSpeed.setText(v);
        boolean arrive = Nav.active && Nav.footer != null;
        place.setText(arrive ? Nav.footer : p);
        place.setVisibility(place.getText().length() == 0 ? GONE : VISIBLE);
        vTop.setText(Nav.active ? Nav.primary : "km/h");
        vPlace.setText(Nav.active && Nav.secondary != null ? Nav.secondary : p);
        // Keterangannya menempel ke angka, dan sejajar tengah bila hanya satu baris.
        float x = Math.min(0, vSpeed.getPaint().measureText(v) - Ui.px(144 - 20 - 14));
        vTop.setTranslationX(x);
        vPlace.setTranslationX(x);
        vTop.setTranslationY(vPlace.getText().length() == 0 ? Ui.px(20) : 0);
    }

    private void showNav() {
        turnBox.setVisibility(Nav.active && videoPkg == null ? VISIBLE : GONE);
        if (Nav.active) {
            if (Nav.icon != null) turnIcon.setImageBitmap(Nav.icon);
            else turnIcon.setImageResource(R.drawable.ic_turn);
            // Ikon bawaan menghadap kanan.
            turnIcon.setScaleX(Nav.icon == null && RoadGraph.side(Nav.secondary) < 0 ? -1 : 1);
            turnIcon.setImageTintList(ColorStateList.valueOf(Ui.ON_ACCENT));
            turnBig.setText(Nav.primary);
            turnSmall.setText(Nav.secondary != null ? Nav.secondary : "");
        }
        if (city != null) city.setNav(Nav.active, Nav.primary, Nav.secondary);
        showWait();
        showSpeed();
    }

    private void openMaps() {
        Context c = getContext();
        if (Nav.active && Nav.open != null) {
            try {
                Nav.open.send();
                return;
            } catch (PendingIntent.CanceledException ignored) { }
        }
        if (!Apps.get(c).launchAny(c, Sidebar.MAPS))
            Toast.makeText(c, "Google Maps or Waze is not installed", Toast.LENGTH_SHORT).show();
    }

    @Override public void onLocation(Location l) {
        if (city != null) city.setLocation(l);
        showWait();
        showSpeed();
    }

    @Override public void onCity(CityMesh m) {
        showWait();
    }

    @Override public void onNavChanged() {
        showNav();
    }

    @Override public void onVisibilityAggregated(boolean v) {
        super.onVisibilityAggregated(v);
        visible = v;
        h.removeCallbacks(stale);
        if (v) {
            h.post(stale);
            showNav();
        }
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Loc.get(getContext()).add(this);
        Nav.add(this);
        CityTiles.get(getContext()).add(this);
        showNav();
    }

    @Override protected void onDetachedFromWindow() {
        Loc.get(getContext()).remove(this);
        Nav.remove(this);
        CityTiles.get(getContext()).remove(this);
        h.removeCallbacks(stale);
        h.removeCallbacks(again);
        super.onDetachedFromWindow();
    }

    /** Penanda mobil di peta datar: selalu di tengah, menghadap ke atas karena petanya yang berputar. */
    private static final class Marker extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();

        Marker(Context c) {
            super(c);
        }

        @Override protected void onDraw(Canvas c) {
            float u = getWidth() / 84f, m = getWidth() / 2f;
            p.setColor(0x4D5B9BD8);
            c.drawCircle(m, m, 38 * u, p);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(m, m, 25 * u, p);
            p.setColor(0xFF3F86CC);
            c.drawCircle(m, m, 20 * u, p);
            arrow.reset();
            arrow.moveTo(m, 27 * u);
            arrow.lineTo(53 * u, 53 * u);
            arrow.lineTo(m, 47 * u);
            arrow.lineTo(31 * u, 53 * u);
            arrow.close();
            p.setColor(0xFFFFFFFF);
            c.drawPath(arrow, p);
        }
    }
}
