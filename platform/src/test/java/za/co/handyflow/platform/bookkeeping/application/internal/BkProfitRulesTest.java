package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BkProfitRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void realisationIsBilledOverTimeValue() {
        assertEquals(d("80.0"), BkProfitRules.realisationPct(d("800"), d("1000")));
        assertEquals(d("33.3"), BkProfitRules.realisationPct(d("100"), d("300")));
        assertEquals(d("0.0"), BkProfitRules.realisationPct(BigDecimal.ZERO, d("500")));
    }
    @Test void noBillableTimeGivesNoRealisation() {
        assertNull(BkProfitRules.realisationPct(d("100"), BigDecimal.ZERO));
        assertNull(BkProfitRules.realisationPct(d("100"), null));
    }
    @Test void revenuePerHourNeedsHours() {
        assertEquals(d("450.00"), BkProfitRules.revenuePerHour(d("1800"), d("4")));
        assertEquals(d("333.33"), BkProfitRules.revenuePerHour(d("1000"), d("3")));
        assertNull(BkProfitRules.revenuePerHour(d("1000"), BigDecimal.ZERO));
    }
    @Test void rangeIsChecked() {
        assertNull(BkProfitRules.rangeProblem(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 9)));
        assertNotNull(BkProfitRules.rangeProblem(null, LocalDate.of(2026, 12, 9)));
        assertNotNull(BkProfitRules.rangeProblem(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 1)));
        assertNotNull(BkProfitRules.rangeProblem(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 12, 9)));
    }
}
