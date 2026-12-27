package com.vagell.kv4pht.ui;

/** How far a station is and in which of eight directions (ADR-0053), on a sphere. */
public final class StationDistance {
    private static final double EARTH_RADIUS_METERS = 6_371_000.0;
    /** Below this, the errors of both positions outweigh the direction. */
    private static final double SHORTEST_WITH_DIRECTION = 100.0;

    private StationDistance() { }

    public static double meters(double fromLat, double fromLon, double toLat, double toLon) {
        double from = Math.toRadians(fromLat);
        double to = Math.toRadians(toLat);
        double latitudes = Math.sin((to - from) / 2);
        double longitudes = Math.sin(Math.toRadians(toLon - fromLon) / 2);
        double haversine = latitudes * latitudes + Math.cos(from) * Math.cos(to) * longitudes * longitudes;
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(haversine)));
    }

    /** 0 is north, clockwise to 7 in the north-west; null for a very near station. */
    public static Integer compassPoint(double fromLat, double fromLon, double toLat, double toLon) {
        if (meters(fromLat, fromLon, toLat, toLon) < SHORTEST_WITH_DIRECTION) return null;
        double from = Math.toRadians(fromLat);
        double to = Math.toRadians(toLat);
        double longitudes = Math.toRadians(toLon - fromLon);
        double bearing = Math.atan2(Math.sin(longitudes) * Math.cos(to),
            Math.cos(from) * Math.sin(to) - Math.sin(from) * Math.cos(to) * Math.cos(longitudes));
        double degrees = (Math.toDegrees(bearing) + 360) % 360;
        return (int) ((degrees + 22.5) / 45) % 8;
    }
}
