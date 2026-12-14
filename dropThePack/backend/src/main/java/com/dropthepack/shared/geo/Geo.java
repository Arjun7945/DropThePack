package com.dropthepack.shared.geo;

import java.util.ArrayList;
import java.util.List;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.PrecisionModel;
import org.locationtech.jts.simplify.DouglasPeuckerSimplifier;

/** JTS helpers. JTS uses x = longitude, y = latitude; SRID 4326 everywhere. */
public final class Geo {

    public static final int SRID = 4326;
    private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), SRID);
    private static final double EARTH_RADIUS_M = 6_371_008.8;
    private static final double METERS_PER_DEGREE = 111_195;

    private Geo() {}

    public static Point point(LatLng p) {
        return point(p.lat(), p.lng());
    }

    public static Point point(double lat, double lng) {
        Point point = FACTORY.createPoint(new Coordinate(lng, lat));
        point.setSRID(SRID);
        return point;
    }

    public static LatLng latLng(Point p) {
        return p == null ? null : new LatLng(p.getY(), p.getX());
    }

    public static LineString line(List<LatLng> points) {
        if (points.size() < 2) {
            throw new IllegalArgumentException("A route needs at least two points");
        }
        Coordinate[] coords = points.stream().map(p -> new Coordinate(p.lng(), p.lat())).toArray(Coordinate[]::new);
        LineString line = FACTORY.createLineString(coords);
        line.setSRID(SRID);
        return line;
    }

    public static List<LatLng> points(LineString line) {
        List<LatLng> out = new ArrayList<>(line.getNumPoints());
        for (Coordinate c : line.getCoordinates()) {
            out.add(new LatLng(c.y, c.x));
        }
        return out;
    }

    /** Great-circle distance in metres. */
    public static double distanceMeters(LatLng a, LatLng b) {
        double dLat = Math.toRadians(b.lat() - a.lat());
        double dLng = Math.toRadians(b.lng() - a.lng());
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(a.lat())) * Math.cos(Math.toRadians(b.lat()))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.min(1, Math.sqrt(h)));
    }

    public static double distanceMeters(Point a, Point b) {
        return distanceMeters(latLng(a), latLng(b));
    }

    /** The same line with fewer points: none moves by more than {@code toleranceMeters}. */
    public static List<LatLng> simplify(List<LatLng> points, double toleranceMeters) {
        if (points.size() < 3) {
            return points;
        }
        var simple = DouglasPeuckerSimplifier.simplify(line(points), toleranceMeters / METERS_PER_DEGREE);
        return simple instanceof LineString l && l.getNumPoints() >= 2 ? points(l) : points;
    }

    /** Where someone is on a path: the share of it still ahead (1 at the start, 0 at the end) and how far off it they are. */
    public record Progress(double remainingFraction, double offPathMeters) {}

    public static Progress progress(List<LatLng> path, LatLng p) {
        double best = Double.MAX_VALUE;
        double doneAtBest = 0;
        double done = 0;
        double lngScale = Math.cos(Math.toRadians(p.lat()));
        for (int i = 1; i < path.size(); i++) {
            LatLng a = path.get(i - 1);
            LatLng b = path.get(i);
            double bx = (b.lng() - a.lng()) * lngScale;
            double by = b.lat() - a.lat();
            double px = (p.lng() - a.lng()) * lngScale;
            double py = p.lat() - a.lat();
            double len2 = bx * bx + by * by;
            double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, (px * bx + py * by) / len2));
            double off = Math.hypot(px - t * bx, py - t * by) * METERS_PER_DEGREE;
            double length = distanceMeters(a, b);
            if (off < best) {
                best = off;
                doneAtBest = done + t * length;
            }
            done += length;
        }
        return new Progress(done == 0 ? 0 : 1 - doneAtBest / done, best);
    }

    /** Rounds a coordinate to roughly 500 m for coarse public display (receiver tracking page). */
    public static LatLng coarse(LatLng p) {
        return new LatLng(Math.round(p.lat() * 200.0) / 200.0, Math.round(p.lng() * 200.0) / 200.0);
    }
}
