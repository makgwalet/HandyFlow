package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class BkBillingRulesTest {
    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test void samePeriodOverlaps() { assertTrue(BkBillingRules.overlaps(d("2026-09-01"), d("2026-09-30"), d("2026-09-01"), d("2026-09-30"))); }
    @Test void sharedSingleDayOverlaps() { assertTrue(BkBillingRules.overlaps(d("2026-09-01"), d("2026-09-15"), d("2026-09-15"), d("2026-09-30"))); }
    @Test void backToBackMonthsDoNot() { assertFalse(BkBillingRules.overlaps(d("2026-09-01"), d("2026-09-30"), d("2026-10-01"), d("2026-10-31"))); }
    @Test void containedRangeOverlaps() { assertTrue(BkBillingRules.overlaps(d("2026-09-10"), d("2026-09-12"), d("2026-09-01"), d("2026-09-30"))); }
    @Test void messageNamesTheInvoiceAndDates() {
        String m = BkBillingRules.retainerOverlapMessage("FPS-CINV-00007", d("2026-09-01"), d("2026-09-30"));
        assertTrue(m.contains("FPS-CINV-00007") && m.contains("1 Sep 2026") && m.contains("30 Sep 2026"));
    }
}
