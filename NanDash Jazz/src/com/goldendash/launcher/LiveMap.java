package com.goldendash.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.location.Location;
import android.view.View;

/**
 * Peta langsung di kotak navigasi: tile OpenStreetMap berpusat di posisi GPS, utara di atas, dengan penanda
 * mobil yang berputar mengikuti arah gerak. Peta cadangan bila 3D dimatikan atau GPU-nya tidak sanggup. Tanpa internet, jalannya digambar dari peta bawaan. Rute Google Maps tidak bisa ditampilkan di sini; petunjuk belokannya digambar DriveCard.
 */
final class LiveMap extends View implements Loc.Listener, Tiles.Listener, CityTiles.Listener {
    private static final int ZOOM = 16, TILE = 256;
    /** Posisi mobil di kotak (pecahan lebar/tinggi): selalu di tengah. */
    private static final float CAR_X = 0.5f, CAR_Y = 0.5f;

    private final String style = Tiles.OSM;
    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG), arrow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint attr = new Paint(Paint.ANTI_ALIAS_FLAG), attrBg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int base = Ui.dark ? 0xFF1B1C1F : 0xFF9FA3A9;
    private static final int BLUE = 0xFF3F86CC;
    private final Paint road = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private final Path arrowPath = new Path();
    private double lat = Double.NaN, lon;
    private float bearing;
    private boolean hasBearing;

    LiveMap(Context c) {
        super(c);
        halo.setColor(0x4D5B9BD8);
        road.setStrokeCap(Paint.Cap.ROUND);
        road.setColor(Ui.dark ? 0xFF4A4D54 : 0xFFD0D3D8);
        ring.setColor(Ui.WHITE);
        dot.setColor(BLUE);
        arrow.setColor(Ui.WHITE);
        attr.setColor(Ui.dark ? 0xCCFFFFFF : 0xCC333333);
        attr.setTextSize(Ui.pxf(10));
        attr.setTextAlign(Paint.Align.RIGHT);
        attrBg.setColor(Ui.dark ? 0x80000000 : 0x99FFFFFF);
        tilePaint.setColorFilter(new ColorMatrixColorFilter(Ui.dark ? darkMatrix() : dimMatrix()));
    }

    /**
     * Peta gelap dari tile terang: balik warna, putar hue 180° supaya air tetap biru dan taman tetap hijau, lalu
     * redupkan supaya serasi dengan tema malam.
     */
    private static ColorMatrix darkMatrix() {
        ColorMatrix m = new ColorMatrix(new float[] {
            -1, 0, 0, 0, 255,
            0, -1, 0, 0, 255,
            0, 0, -1, 0, 255,
            0, 0, 0, 1, 0,
        });
        m.postConcat(new ColorMatrix(new float[] {
            -0.574f, 1.430f, 0.144f, 0, 0,
            0.426f, 0.430f, 0.144f, 0, 0,
            0.426f, 1.430f, -0.856f, 0, 0,
            0, 0, 0, 1, 0,
        }));
        m.postConcat(new ColorMatrix(new float[] {
            0.70f, 0, 0, 0, 14,
            0, 0.70f, 0, 0, 15,
            0, 0, 0.72f, 0, 18,
            0, 0, 0, 1, 0,
        }));
        return m;
    }

    /** Tema siang: warna tile diredupkan dan dibuat hampir abu-abu supaya tidak silau. */
    private static ColorMatrix dimMatrix() {
        ColorMatrix m = new ColorMatrix();
        m.setSaturation(0.35f);
        ColorMatrix d = new ColorMatrix();
        d.setScale(0.78f, 0.79f, 0.81f, 1);
        m.postConcat(d);
        return m;
    }

    boolean hasFix() {
        return !Double.isNaN(lat);
    }

    @Override public void onLocation(Location l) {
        if (l == null) return;
        boolean moved = Double.isNaN(lat) || Math.abs(l.getLatitude() - lat) > 2e-6 || Math.abs(l.getLongitude() - lon) > 2e-6;
        // Arah dari GPS hanya bermakna saat bergerak; saat diam pertahankan arah terakhir.
        boolean turn = l.hasBearing() && l.getSpeed() > 1f && Math.abs(l.getBearing() - bearing) > 3f;
        if (!moved && !turn) return;
        lat = l.getLatitude();
        lon = l.getLongitude();
        if (l.hasBearing() && l.getSpeed() > 1f) {
            bearing = l.getBearing();
            hasBearing = true;
        }
        CityTiles.get(getContext()).near(lat, lon, Float.NaN);
        invalidate();
    }

    @Override public void onCity(CityMesh m) {
        invalidate();
    }

    /** Jalan dari peta bawaan, di bawah gambar peta: terlihat di tempat yang gambarnya belum ada. */
    private void roads(Canvas c, float cx, float cy, float ts) {
        CityMesh m = CityTiles.get(getContext()).mesh();
        if (m == null) return;
        // Satu tile zoom 14 selebar empat tile zoom 16.
        float k = ts * 4 / m.scale;
        float ox = cx + (float) (m.cx - CityMesh.tileX(lon)) * ts * 4, oy = cy + (float) (m.cy - CityMesh.tileY(lat)) * ts * 4;
        for (RoadGraph.Edge e : m.graph.edges) {
            road.setStrokeWidth(Math.max(Ui.pxf(2), e.width * k));
            c.drawLine(ox + e.ax * k, oy + e.az * k, ox + e.bx * k, oy + e.bz * k, road);
        }
    }

    @Override public void onTile() {
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (Double.isNaN(lat)) return;
        float w = getWidth(), h = getHeight(), ts = Ui.pxf(TILE);
        int n = 1 << ZOOM;
        // Proyeksi Web Mercator: posisi dalam satuan tile.
        double rad = Math.toRadians(lat);
        double tx = (lon + 180.0) / 360.0 * n;
        double ty = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0 * n;
        float cx = w * CAR_X, cy = h * CAR_Y;

        c.drawColor(base);
        roads(c, cx, cy, ts);
        Tiles tiles = Tiles.get(getContext());
        int x0 = (int) Math.floor(tx - cx / ts), x1 = (int) Math.floor(tx + (w - cx) / ts);
        int y0 = (int) Math.floor(ty - cy / ts), y1 = (int) Math.floor(ty + (h - cy) / ts);
        for (int y = y0; y <= y1; y++) {
            if (y < 0 || y >= n) continue;
            for (int x = x0; x <= x1; x++) {
                Bitmap b = tiles.get(style, ZOOM, ((x % n) + n) % n, y);
                if (b == null) continue;
                float left = cx + (float) ((x - tx) * ts), top = cy + (float) ((y - ty) * ts);
                dst.set(left, top, left + ts, top + ts);
                c.drawBitmap(b, null, dst, tilePaint);
            }
        }

        // Penanda mobil: lingkaran biru bertepi putih dengan panah arah gerak.
        c.drawCircle(cx, cy, Ui.pxf(24), halo);
        c.drawCircle(cx, cy, Ui.pxf(14), ring);
        c.drawCircle(cx, cy, Ui.pxf(11), dot);
        if (hasBearing) {
            float r = Ui.pxf(7);
            arrowPath.reset();
            arrowPath.moveTo(0, -r);
            arrowPath.lineTo(r * 0.75f, r * 0.8f);
            arrowPath.lineTo(0, r * 0.4f);
            arrowPath.lineTo(-r * 0.75f, r * 0.8f);
            arrowPath.close();
            c.save();
            c.translate(cx, cy);
            c.rotate(bearing);
            c.drawPath(arrowPath, arrow);
            c.restore();
        } else {
            c.drawCircle(cx, cy, Ui.pxf(4), arrow);
        }

        // Atribusi wajib OpenStreetMap, kecil di pojok kanan bawah.
        float tw = attr.measureText(Tiles.ATTRIBUTION), pad = Ui.pxf(5), th = Ui.pxf(14);
        dst.set(w - tw - pad * 2 - Ui.pxf(16), h - Ui.pxf(8) - th, w - Ui.pxf(16), h - Ui.pxf(8));
        c.drawRoundRect(dst, Ui.pxf(4), Ui.pxf(4), attrBg);
        c.drawText(Tiles.ATTRIBUTION, w - Ui.pxf(16) - pad, h - Ui.pxf(8) - Ui.pxf(4), attr);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        Loc.get(getContext()).add(this);
        Tiles.get(getContext()).add(this);
        CityTiles.get(getContext()).add(this);
    }

    @Override protected void onDetachedFromWindow() {
        Loc.get(getContext()).remove(this);
        Tiles.get(getContext()).remove(this);
        CityTiles.get(getContext()).remove(this);
        super.onDetachedFromWindow();
    }
}
