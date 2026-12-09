package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BkAgingRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    @Test void bucketsByDaysPastDue() {
        assertEquals("CURRENT", BkAgingRules.bucket(LocalDate.of(2026, 12, 9), TODAY));
        assertEquals("CURRENT", BkAgingRules.bucket(LocalDate.of(2026, 12, 20), TODAY));
        assertEquals("D1_30", BkAgingRules.bucket(LocalDate.of(2026, 12, 8), TODAY));
        assertEquals("D1_30", BkAgingRules.bucket(LocalDate.of(2026, 11, 9), TODAY));
        assertEquals("D31_60", BkAgingRules.bucket(LocalDate.of(2026, 11, 8), TODAY));
        assertEquals("D31_60", BkAgingRules.bucket(LocalDate.of(2026, 10, 10), TODAY));
        assertEquals("D61_90", BkAgingRules.bucket(LocalDate.of(2026, 10, 9), TODAY));
        assertEquals("D61_90", BkAgingRules.bucket(LocalDate.of(2026, 9, 10), TODAY));
        assertEquals("D90_PLUS", BkAgingRules.bucket(LocalDate.of(2026, 9, 9), TODAY));
    }
    @Test void onlySentUnpaidInvoicesAreOwed() {
        BigDecimal hundred = new BigDecimal("100.00");
        assertTrue(BkAgingRules.isOwed("SENT", hundred, BigDecimal.ZERO));
        assertTrue(BkAgingRules.isOwed("PARTIAL", hundred, new BigDecimal("40")));
        assertTrue(BkAgingRules.isOwed("OVERDUE", hundred, BigDecimal.ZERO));
        assertFalse(BkAgingRules.isOwed("DRAFT", hundred, BigDecimal.ZERO));
        assertFalse(BkAgingRules.isOwed("PAID", hundred, hundred));
        assertFalse(BkAgingRules.isOwed("VOID", hundred, BigDecimal.ZERO));
        assertFalse(BkAgingRules.isOwed("SENT", hundred, hundred));
    }
}
