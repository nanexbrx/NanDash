package com.goldendash.launcher;

import android.content.Context;
import android.location.Location;
import android.location.LocationManager;
import android.os.SystemClock;

/** Simulasi mobil berjalan ±48 km/jam selama 40 detik di jalan terdekat, untuk mengukur kelancaran sambil parkir. */
final class Drive {
    private static final float SPEED = 13.3f;

    private final Loc loc;
    private final Location before;
    private final CityMesh mesh;
    private final float[] path;
    private final boolean nav;
    private int t;

    Drive(Context c, boolean nav) {
        loc = Loc.get(c);
        before = loc.last();
        mesh = CityTiles.get(c).mesh();
        this.nav = nav;
        RoadGraph.Match m = mesh == null || before == null ? null : mesh.graph.match(
                (float) (CityMesh.tileX(before.getLongitude()) - mesh.cx) * mesh.scale,
                (float) (CityMesh.tileY(before.getLatitude()) - mesh.cy) * mesh.scale, Float.NaN);
        path = m == null ? null : mesh.graph.path(m, 540, null, 0, 0).pts;
    }

    boolean step() {
        if (path == null || path.length < 4 || t >= 40) return false;
        float at = t++ * SPEED, left = CityRenderer.length(path) - at;
        if (left < 20) return false;
        float[] p = CityRenderer.slice(path, at, at + 12);
        if (p.length < 4) return false;
        double n = 1 << CityMesh.ZOOM, x = mesh.cx + p[0] / mesh.scale, y = mesh.cy + p[1] / mesh.scale;
        Location l = new Location(LocationManager.GPS_PROVIDER);
        l.setLongitude(x / n * 360 - 180);
        l.setLatitude(Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y / n)))));
        l.setSpeed(SPEED);
        l.setBearing((float) ((Math.toDegrees(Math.atan2(p[2] - p[0], p[1] - p[3])) + 360) % 360));
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        if (nav) Nav.set(Math.round(left / 10) * 10 + " m", "Turn left (demo)", "Demo", null, null);
        loc.onLocationChanged(l);
        return true;
    }

    void end() {
        if (nav) Nav.clear();
        if (before != null && t > 0) loc.onLocationChanged(before);
        t = 999;
    }
}
