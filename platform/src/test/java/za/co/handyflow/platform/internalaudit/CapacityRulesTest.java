package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.CapacityRules;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CapacityRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void daysAreCheckedForRangeAndHalfDays() {
        assertNull(CapacityRules.daysProblem(d("0"), CapacityRules.MAX_AVAILABLE, true));
        assertNull(CapacityRules.daysProblem(d("12.5"), CapacityRules.MAX_AVAILABLE, true));
        assertNotNull(CapacityRules.daysProblem(d("0"), CapacityRules.MAX_AVAILABLE, false));
        assertNotNull(CapacityRules.daysProblem(d("-1"), CapacityRules.MAX_AVAILABLE, true));
        assertNotNull(CapacityRules.daysProblem(d("367"), CapacityRules.MAX_AVAILABLE, true));
        assertNotNull(CapacityRules.daysProblem(d("1.3"), CapacityRules.MAX_AVAILABLE, true));
        assertNotNull(CapacityRules.daysProblem(null, CapacityRules.MAX_AVAILABLE, true));
        assertNull(CapacityRules.daysProblem(d("1000"), CapacityRules.MAX_BUDGET, true));
        assertNotNull(CapacityRules.daysProblem(d("1001"), CapacityRules.MAX_BUDGET, true));
    }

    @Test
    void auditorLoad() {
        assertEquals("OK", CapacityRules.loadStatus(d("200"), d("100")));
        assertEquals("FULL", CapacityRules.loadStatus(d("200"), d("180")));
        assertEquals("FULL", CapacityRules.loadStatus(d("200"), d("200")));
        assertEquals("OVER", CapacityRules.loadStatus(d("200"), d("200.5")));
        assertEquals("UNSET", CapacityRules.loadStatus(null, d("10")));
        assertEquals("OK", CapacityRules.loadStatus(null, d("0")));
        assertEquals("OVER", CapacityRules.loadStatus(d("0"), d("1")));
        assertEquals("OK", CapacityRules.loadStatus(d("0"), d("0")));
    }

    @Test
    void entryLoad() {
        assertEquals("NO_BUDGET", CapacityRules.entryStatus(null, d("5")));
        assertEquals("UNSTAFFED", CapacityRules.entryStatus(d("20"), d("0")));
        assertEquals("UNDER", CapacityRules.entryStatus(d("20"), d("10")));
        assertEquals("MATCHED", CapacityRules.entryStatus(d("20"), d("20")));
        assertEquals("OVER", CapacityRules.entryStatus(d("20"), d("25")));
        assertEquals("MATCHED", CapacityRules.entryStatus(d("0"), d("0")));
    }
}
