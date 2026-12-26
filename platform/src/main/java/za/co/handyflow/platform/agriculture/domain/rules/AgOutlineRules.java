package za.co.handyflow.platform.agriculture.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * The shape of a field or camp: checking the corners a person clicked, turning them into text and back, and working out the area.
 * Pure: no database. The area is the flat area of the shape on a local projection, good for a farm-sized shape; it is a guide to
 * compare with the typed size, not a survey. See docs/agriculture/AGRICULTURE-AREA-OUTLINES-2026-12-26.md.
 */
public final class AgOutlineRules {

    private AgOutlineRules() {}

    public static final int MIN_POINTS = 3;
    public static final int MAX_POINTS = 200;
    private static final double EARTH_RADIUS_M = 6_371_008.8;

    public record Point(double latitude, double longitude) {}

    /**
     * Checks the corners and returns them cleaned: rounded to 6 places (about 10 cm), a repeated last corner dropped. Throws
     * IllegalArgumentException (a 400) for fewer than 3 or more than 200 corners, a corner that is not a real place, two corners in
     * a row at the same place, no area, or sides that cross each other.
     */
    public static List<Point> clean(List<Point> raw) {
        if (raw == null) throw new IllegalArgumentException("Click at least 3 corners to draw an outline.");
        List<Point> pts = new ArrayList<>();
        for (Point p : raw) {
            if (p == null || Double.isNaN(p.latitude()) || Double.isNaN(p.longitude()) || Double.isInfinite(p.latitude()) || Double.isInfinite(p.longitude())
                    || p.latitude() < -90 || p.latitude() > 90 || p.longitude() < -180 || p.longitude() > 180) {
                throw new IllegalArgumentException("A corner is not a real place. Latitude must be between -90 and 90 and longitude between -180 and 180.");
            }
            pts.add(new Point(round6(p.latitude()), round6(p.longitude())));
        }
        if (pts.size() > 1 && pts.get(0).equals(pts.get(pts.size() - 1))) pts.remove(pts.size() - 1);
        if (pts.size() < MIN_POINTS) throw new IllegalArgumentException("Click at least " + MIN_POINTS + " corners to draw an outline.");
        if (pts.size() > MAX_POINTS) throw new IllegalArgumentException("An outline can have at most " + MAX_POINTS + " corners.");
        for (int i = 0; i < pts.size(); i++) {
            if (pts.get(i).equals(pts.get((i + 1) % pts.size()))) throw new IllegalArgumentException("Two corners in a row are at the same place. Remove one.");
        }
        if (crosses(pts)) throw new IllegalArgumentException("The sides of the outline cross each other. Move a corner so the outline does not cross itself.");
        if (areaHectares(pts).signum() <= 0) throw new IllegalArgumentException("The outline has no area. Move the corners apart.");
        return List.copyOf(pts);
    }

    /** Area in hectares, to 2 places. Zero for fewer than 3 corners. */
    public static BigDecimal areaHectares(List<Point> pts) {
        if (pts == null || pts.size() < MIN_POINTS) return BigDecimal.ZERO.setScale(2);
        double lat0 = 0, lng0 = 0;
        for (Point p : pts) { lat0 += p.latitude(); lng0 += p.longitude(); }
        lat0 /= pts.size(); lng0 /= pts.size();
        double cos = Math.cos(Math.toRadians(lat0));
        double sum = 0;
        for (int i = 0; i < pts.size(); i++) {
            Point a = pts.get(i), b = pts.get((i + 1) % pts.size());
            double ax = Math.toRadians(a.longitude() - lng0) * cos * EARTH_RADIUS_M, ay = Math.toRadians(a.latitude() - lat0) * EARTH_RADIUS_M;
            double bx = Math.toRadians(b.longitude() - lng0) * cos * EARTH_RADIUS_M, by = Math.toRadians(b.latitude() - lat0) * EARTH_RADIUS_M;
            sum += ax * by - bx * ay;
        }
        return BigDecimal.valueOf(Math.abs(sum) / 2.0 / 10_000.0).setScale(2, RoundingMode.HALF_UP);
    }

    /** "lat,lng;lat,lng;..." with 6 places. */
    public static String toText(List<Point> pts) {
        StringBuilder sb = new StringBuilder();
        for (Point p : pts) {
            if (sb.length() > 0) sb.append(';');
            sb.append(String.format(java.util.Locale.ROOT, "%.6f,%.6f", p.latitude(), p.longitude()));
        }
        return sb.toString();
    }

    /** Reads the stored text back. A malformed value is a stored-data fault, so it throws IllegalStateException. */
    public static List<Point> fromText(String text) {
        if (text == null || text.isBlank()) throw new IllegalStateException("The stored outline is empty.");
        List<Point> out = new ArrayList<>();
        for (String part : text.split(";")) {
            String[] ll = part.split(",");
            if (ll.length != 2) throw new IllegalStateException("The stored outline is not readable.");
            try { out.add(new Point(Double.parseDouble(ll[0]), Double.parseDouble(ll[1]))); }
            catch (NumberFormatException e) { throw new IllegalStateException("The stored outline is not readable."); }
        }
        return out;
    }

    /** True when any two sides that are not next to each other touch or cross. */
    static boolean crosses(List<Point> p) {
        int n = p.size();
        for (int i = 0; i < n; i++) {
            Point a = p.get(i), b = p.get((i + 1) % n);
            for (int j = i + 1; j < n; j++) {
                if (j == i + 1 || (i == 0 && j == n - 1)) continue;   // sides that share a corner
                Point c = p.get(j), d = p.get((j + 1) % n);
                if (segmentsTouch(a, b, c, d)) return true;
            }
        }
        return false;
    }

    private static boolean segmentsTouch(Point a, Point b, Point c, Point d) {
        double d1 = cross(c, d, a), d2 = cross(c, d, b), d3 = cross(a, b, c), d4 = cross(a, b, d);
        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true;
        return (d1 == 0 && within(c, d, a)) || (d2 == 0 && within(c, d, b)) || (d3 == 0 && within(a, b, c)) || (d4 == 0 && within(a, b, d));
    }

    private static double cross(Point o, Point a, Point b) {
        return (a.longitude() - o.longitude()) * (b.latitude() - o.latitude()) - (a.latitude() - o.latitude()) * (b.longitude() - o.longitude());
    }

    private static boolean within(Point a, Point b, Point p) {
        return Math.min(a.longitude(), b.longitude()) <= p.longitude() && p.longitude() <= Math.max(a.longitude(), b.longitude())
                && Math.min(a.latitude(), b.latitude()) <= p.latitude() && p.latitude() <= Math.max(a.latitude(), b.latitude());
    }

    private static double round6(double v) { return Math.round(v * 1_000_000d) / 1_000_000d; }
}
