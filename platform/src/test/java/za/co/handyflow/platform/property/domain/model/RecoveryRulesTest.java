package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RecoveryRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void onlyRecoverableItemsCount() {
        assertEquals(d("150000.00"), RecoveryRules.recoverableTotal(List.of(new RecoveryRules.Item(d("100000"), true), new RecoveryRules.Item(d("50000"), true), new RecoveryRules.Item(d("20000"), false))));
    }
    @Test void areaShareLeavesVacancyWithLandlord() {
        // 250 of 1000 sqm lettable
        assertEquals(d("25.0000"), RecoveryRules.sharePercent("AREA", null, d("250"), d("1000")));
        assertNull(RecoveryRules.sharePercent("AREA", null, null, d("1000")));
        assertNull(RecoveryRules.sharePercent("AREA", null, d("1200"), d("1000")));
        assertEquals(d("12.5000"), RecoveryRules.sharePercent("LEASE_PERCENT", d("12.5"), null, null));
        assertNull(RecoveryRules.sharePercent("LEASE_PERCENT", null, d("100"), d("1000")));
    }
    @Test void shareAmount() { assertEquals(d("37500.00"), RecoveryRules.shareAmount(d("150000.00"), d("25.0000"))); }
    @Test void chargeHeldToCap() {
        assertEquals(d("5000.00"), RecoveryRules.charge(d("5000.00"), d("30000"), null));
        assertEquals(d("3000.00"), RecoveryRules.charge(d("5000.00"), d("30000"), d("10")));   // 10% of 30000
        assertEquals(d("2000.00"), RecoveryRules.charge(d("2000.00"), d("30000"), d("10")));
        assertEquals(d("0.00"), RecoveryRules.charge(d("-400.00"), d("30000"), d("10")));
    }
    @Test void outcomes() {
        assertEquals("REFUND_DUE", RecoveryRules.outcome(d("-400.00"), d("0.00")));
        assertEquals("CHARGE", RecoveryRules.outcome(d("500.00"), d("500.00")));
        assertEquals("NIL", RecoveryRules.outcome(d("0.00"), d("0.00")));
    }
    @Test void sharesOver100Rejected() {
        assertNull(RecoveryRules.sharesProblem(List.of(d("60"), d("40"))));
        assertNotNull(RecoveryRules.sharesProblem(List.of(d("60"), d("45"))));
    }
}
