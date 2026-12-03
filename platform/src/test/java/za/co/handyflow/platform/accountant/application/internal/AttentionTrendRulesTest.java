package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AttentionTrendRulesTest {
    private static List<BigDecimal> v(String... s) { List<BigDecimal> l = new ArrayList<>(); for (String x : s) l.add(new BigDecimal(x)); return l; }

    @Test void fewerThanTwoPointsIsUnknown() {
        assertEquals(AttentionTrendRules.UNKNOWN, AttentionTrendRules.change(v("5")).direction());
        assertEquals(AttentionTrendRules.UNKNOWN, AttentionTrendRules.change(List.of()).direction());
        assertEquals(AttentionTrendRules.UNKNOWN, AttentionTrendRules.change(null).direction());
    }
    @Test void fallingIsBetter() {
        var c = AttentionTrendRules.change(v("10", "8", "5"));
        assertEquals(AttentionTrendRules.BETTER, c.direction());
        assertEquals(0, new BigDecimal("-5").compareTo(c.difference()));
        assertEquals(0, new BigDecimal("-50").compareTo(c.percent()));
    }
    @Test void risingIsWorse() {
        var c = AttentionTrendRules.change(v("4", "6"));
        assertEquals(AttentionTrendRules.WORSE, c.direction());
        assertEquals(0, new BigDecimal("50").compareTo(c.percent()));
    }
    @Test void unchangedIsSame() {
        assertEquals(AttentionTrendRules.SAME, AttentionTrendRules.change(v("3", "9", "3")).direction());
    }
    @Test void startingFromZeroHasNoPercent() {
        var c = AttentionTrendRules.change(v("0", "4"));
        assertEquals(AttentionTrendRules.WORSE, c.direction());
        assertNull(c.percent());
    }
    @Test void thinKeepsFirstAndLastAndTheLimit() {
        List<BigDecimal> in = new ArrayList<>(); for (int i = 0; i < 100; i++) in.add(BigDecimal.valueOf(i));
        List<BigDecimal> out = AttentionTrendRules.thin(in, 10);
        assertEquals(10, out.size());
        assertEquals(0, BigDecimal.ZERO.compareTo(out.get(0)));
        assertEquals(0, BigDecimal.valueOf(99).compareTo(out.get(9)));
    }
    @Test void thinLeavesShortListsAlone() {
        assertEquals(3, AttentionTrendRules.thin(v("1", "2", "3"), 10).size());
    }
}
