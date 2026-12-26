package za.co.handyflow.platform.agriculture.domain.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules.Point;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgOutlineRulesTest {

    private static final double M_PER_DEG = 111_195.08;   // one degree of latitude on the sphere used by the rules

    private static Point p(double lat, double lng) { return new Point(lat, lng); }

    /** A rectangle of the given sides in metres, south-west corner at (lat, lng). */
    private static List<Point> rect(double lat, double lng, double northMetres, double eastMetres) {
        double dLat = northMetres / M_PER_DEG;
        double dLng = eastMetres / (M_PER_DEG * Math.cos(Math.toRadians(lat + dLat / 2)));
        return List.of(p(lat, lng), p(lat + dLat, lng), p(lat + dLat, lng + dLng), p(lat, lng + dLng));
    }

    private static void bad(List<Point> pts, String fragment) {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> AgOutlineRules.clean(pts));
        assertTrue(e.getMessage().contains(fragment), e.getMessage());
    }

    @Test
    @DisplayName("a 100 m by 100 m square is about one hectare and a 1 km square about 100 hectares, wherever it is")
    void area() {
        double one = AgOutlineRules.areaHectares(rect(-26.2, 28.0, 100, 100)).doubleValue();
        assertTrue(one > 0.99 && one < 1.01, "got " + one);
        double hundred = AgOutlineRules.areaHectares(rect(-33.9, 18.5, 1000, 1000)).doubleValue();
        assertTrue(hundred > 99.0 && hundred < 101.0, "got " + hundred);
        double far = AgOutlineRules.areaHectares(rect(-22.0, 30.0, 100, 100)).doubleValue();
        assertTrue(far > 0.99 && far < 1.01, "got " + far);
    }

    @Test
    @DisplayName("the area is the same going clockwise or anticlockwise, and is shown to 2 places")
    void areaDirection() {
        List<Point> a = new ArrayList<>(rect(-26.2, 28.0, 300, 200));
        List<Point> b = new ArrayList<>(a);
        java.util.Collections.reverse(b);
        assertEquals(AgOutlineRules.areaHectares(a), AgOutlineRules.areaHectares(b));
        assertEquals(2, AgOutlineRules.areaHectares(a).scale());
        assertEquals(0, AgOutlineRules.areaHectares(List.of(p(1, 1), p(2, 2))).compareTo(BigDecimal.ZERO));
    }

    @Test
    @DisplayName("an L-shaped outline is accepted and has the right area")
    void concave() {
        double d = 100 / M_PER_DEG;
        List<Point> l = List.of(p(-26.0, 28.0), p(-26.0 + 2 * d, 28.0), p(-26.0 + 2 * d, 28.0 + d / Math.cos(Math.toRadians(26.0))),
                p(-26.0 + d, 28.0 + d / Math.cos(Math.toRadians(26.0))), p(-26.0 + d, 28.0 + 2 * d / Math.cos(Math.toRadians(26.0))),
                p(-26.0, 28.0 + 2 * d / Math.cos(Math.toRadians(26.0))));
        double ha = AgOutlineRules.clean(l).size() == 6 ? AgOutlineRules.areaHectares(l).doubleValue() : 0;
        assertTrue(ha > 2.9 && ha < 3.1, "got " + ha);
    }

    @Test
    @DisplayName("a repeated last corner is dropped; corners are rounded to 6 places")
    void cleaned() {
        List<Point> in = new ArrayList<>(rect(-26.2, 28.0, 100, 100));
        in.add(in.get(0));
        assertEquals(4, AgOutlineRules.clean(in).size());
        List<Point> r = AgOutlineRules.clean(List.of(p(-26.12345678, 28.0), p(-26.12345678, 28.001), p(-26.1224, 28.001)));
        assertEquals(-26.123457, r.get(0).latitude());
    }

    @Test
    @DisplayName("fewer than 3 or more than 200 corners are refused")
    void counts() {
        bad(List.of(p(1, 1), p(1, 2)), "at least 3");
        bad(null, "at least 3");
        List<Point> many = new ArrayList<>();
        for (int i = 0; i < 201; i++) {
            double a = 2 * Math.PI * i / 201;
            many.add(p(-26.0 + 0.01 * Math.sin(a), 28.0 + 0.01 * Math.cos(a)));
        }
        bad(many, "at most 200");
        assertEquals(200, AgOutlineRules.clean(many.subList(0, 200)).size());
    }

    @Test
    @DisplayName("a corner that is not a real place is refused, including not-a-number")
    void places() {
        bad(List.of(p(91, 0), p(0, 1), p(1, 1)), "not a real place");
        bad(List.of(p(0, 181), p(0, 1), p(1, 1)), "not a real place");
        bad(List.of(p(Double.NaN, 0), p(0, 1), p(1, 1)), "not a real place");
        bad(List.of(p(Double.POSITIVE_INFINITY, 0), p(0, 1), p(1, 1)), "not a real place");
        bad(java.util.Arrays.asList(p(0, 0), null, p(1, 1)), "not a real place");
    }

    @Test
    @DisplayName("sides that cross, touch or double back are refused, and so is a flat line")
    void shapes() {
        bad(List.of(p(0, 0), p(1, 1), p(1, 0), p(0, 1)), "cross");                      // bow tie
        bad(List.of(p(0, 0), p(0, 2), p(2, 2), p(2, 0), p(0, 1.0), p(1, 1)), "cross");  // a corner lands on a side
        bad(List.of(p(0, 0), p(0, 4), p(4, 4), p(4, 2), p(0, 2)), "cross");            // a corner rests on another side, nothing else touches
        bad(List.of(p(0, 0), p(0, 1), p(0, 2)), "no area");                            // all in a line
        bad(List.of(p(0, 0), p(0, 1), p(0, 1.0000001), p(1, 1)), "same place");        // rounds to the same corner
    }

    @Test
    @DisplayName("text round trip keeps the corners; unreadable stored text is a server fault, not a bad request")
    void text() {
        List<Point> pts = AgOutlineRules.clean(rect(-26.2, 28.0, 100, 100));
        String t = AgOutlineRules.toText(pts);
        assertEquals(3L, t.chars().filter(c -> c == ';').count());
        assertTrue(t.startsWith("-26.200000,28.000000;"), t);
        assertEquals(pts, AgOutlineRules.fromText(t));
        assertThrows(IllegalStateException.class, () -> AgOutlineRules.fromText(""));
        assertThrows(IllegalStateException.class, () -> AgOutlineRules.fromText("1,2;3"));
        assertThrows(IllegalStateException.class, () -> AgOutlineRules.fromText("a,b"));
        assertThrows(IllegalStateException.class, () -> AgOutlineRules.fromText("1,2,3;4,5"));
    }
}
