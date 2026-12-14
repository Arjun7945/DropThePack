package com.dropthepack.shared.geo;

import java.util.ArrayList;
import java.util.List;

/** Google encoded polyline algorithm (precision 5), as returned by the Routes API. */
public final class PolylineCodec {

    private PolylineCodec() {}

    public static List<LatLng> decode(String encoded) {
        List<LatLng> points = new ArrayList<>();
        int index = 0;
        int lat = 0;
        int lng = 0;
        while (index < encoded.length()) {
            int[] r = next(encoded, index);
            lat += r[0];
            index = r[1];
            r = next(encoded, index);
            lng += r[0];
            index = r[1];
            points.add(new LatLng(lat / 1e5, lng / 1e5));
        }
        return points;
    }

    public static String encode(List<LatLng> points) {
        StringBuilder sb = new StringBuilder();
        long prevLat = 0;
        long prevLng = 0;
        for (LatLng p : points) {
            long lat = Math.round(p.lat() * 1e5);
            long lng = Math.round(p.lng() * 1e5);
            write(sb, lat - prevLat);
            write(sb, lng - prevLng);
            prevLat = lat;
            prevLng = lng;
        }
        return sb.toString();
    }

    private static int[] next(String s, int index) {
        int result = 0;
        int shift = 0;
        int b;
        do {
            b = s.charAt(index++) - 63;
            result |= (b & 0x1f) << shift;
            shift += 5;
        } while (b >= 0x20);
        int value = (result & 1) != 0 ? ~(result >> 1) : (result >> 1);
        return new int[] {value, index};
    }

    private static void write(StringBuilder sb, long value) {
        long v = value < 0 ? ~(value << 1) : (value << 1);
        while (v >= 0x20) {
            sb.append((char) ((0x20 | (v & 0x1f)) + 63));
            v >>= 5;
        }
        sb.append((char) (v + 63));
    }
}
