package com.dropthepack.delivery.internal.app;

import com.dropthepack.shared.geo.LatLng;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * PostGIS questions about a shipment's stored route. Fractions run from 0 (pickup) to 1 (drop).
 * Linear referencing functions need geometry, so geography is cast; at city-to-city scale the
 * difference is negligible.
 */
@Component
public class RouteGeometry {

    private final NamedParameterJdbcTemplate jdbc;

    RouteGeometry(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Where along the route the point's closest position lies, and how far the point is from the route (metres). */
    public Projection project(UUID shipmentId, LatLng p) {
        return jdbc.queryForObject("""
                SELECT ST_LineLocatePoint(route::geometry, ST_GeomFromText(:p, 4326)) AS f,
                       ST_Distance(route, ST_GeogFromText(:p)) AS d
                FROM shipment WHERE id = :id
                """, new MapSqlParameterSource("id", shipmentId).addValue("p", wkt(p)),
                (rs, i) -> new Projection(rs.getDouble("f"), rs.getDouble("d")));
    }

    public LatLng pointAt(UUID shipmentId, double fraction) {
        return jdbc.queryForObject("""
                SELECT ST_Y(pt) AS lat, ST_X(pt) AS lng
                FROM (SELECT ST_LineInterpolatePoint(route::geometry, :f) AS pt FROM shipment WHERE id = :id) x
                """, new MapSqlParameterSource("id", shipmentId).addValue("f", Math.max(0, Math.min(1, fraction))),
                (rs, i) -> new LatLng(rs.getDouble("lat"), rs.getDouble("lng")));
    }

    /** The part of the route between two fractions, as points (for maps). */
    public List<LatLng> slice(UUID shipmentId, double from, double to) {
        if (to <= from) {
            return List.of();
        }
        return jdbc.query("""
                SELECT ST_Y(d.geom) AS lat, ST_X(d.geom) AS lng
                FROM (SELECT (ST_DumpPoints(ST_LineSubstring(route::geometry, :a, :b))).geom AS geom
                      FROM shipment WHERE id = :id) d
                """, new MapSqlParameterSource("id", shipmentId).addValue("a", from).addValue("b", to),
                (rs, i) -> new LatLng(rs.getDouble("lat"), rs.getDouble("lng")));
    }

    public static String wkt(LatLng p) {
        return "POINT(%s %s)".formatted(p.lng(), p.lat());
    }

    public static String wkt(List<LatLng> line) {
        return "LINESTRING(" + line.stream().map(p -> p.lng() + " " + p.lat()).collect(Collectors.joining(",")) + ")";
    }

    public record Projection(double fraction, double distanceMeters) {}
}
