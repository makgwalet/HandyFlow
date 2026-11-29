package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.VatRules;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class VatRerateRulesTest {
    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static VatRules.Treatment t(boolean reg, String rate) { return new VatRules.Treatment(reg, n(rate), true, null); }

    @Test void aStandardLineMovesToTheRateInForceOnTheIssueDay() {
        assertEquals(n("15.00"), VatRerateRules.rateAtIssue(n("14.00"), true, n("15.00"), n("14.00")));
        assertEquals(n("14.00"), VatRerateRules.rateAtIssue(n("15.00"), true, n("14.00"), n("15.00")));
        assertEquals(n("15.00"), VatRerateRules.rateAtIssue(n("15.00"), true, n("15.00"), n("15.00")));
    }

    @Test void zeroRatedAndExemptLinesStayAtZero() {
        assertEquals(n("0.00"), VatRerateRules.rateAtIssue(n("0.00"), true, n("15.00"), n("14.00")));
        assertEquals(n("0.00"), VatRerateRules.rateAtIssue(null, true, n("15.00"), null));
    }

    @Test void aCompanyNotRegisteredOnTheIssueDayChargesNothing() {
        assertEquals(n("0.00"), VatRerateRules.rateAtIssue(n("15.00"), false, n("15.00"), n("15.00")));
    }

    @Test void aManualRateThatWasNeverTheStandardIsLeftAlone() {
        assertEquals(n("10.00"), VatRerateRules.rateAtIssue(n("10.00"), true, n("15.00"), n("15.00")));
        assertTrue(VatRerateRules.isManual(n("10.00"), n("15.00")));
        assertFalse(VatRerateRules.isManual(n("15.00"), n("15.00")));
        assertFalse(VatRerateRules.isManual(n("0.00"), n("15.00")));
    }

    @Test void whenTheOldStandardRateIsUnknownAPositiveRateIsReadAsStandard() {
        assertEquals(n("15.00"), VatRerateRules.rateAtIssue(n("14.00"), true, n("15.00"), null));
        assertFalse(VatRerateRules.isManual(n("14.00"), null));
    }

    @Test void aChangeOfRateOrRegistrationInThePeriodIsFlagged() {
        assertTrue(VatRerateRules.spansRateChange(t(true, "14.00"), t(true, "15.00")));
        assertTrue(VatRerateRules.spansRateChange(t(false, "0.00"), t(true, "15.00")));
        assertFalse(VatRerateRules.spansRateChange(t(true, "15.00"), t(true, "15.00")));
        assertFalse(VatRerateRules.spansRateChange(null, t(true, "15.00")));
    }

    @Test void theReviewNoteSaysWhatChanged() {
        String s = VatRerateRules.reviewNote("INV-9", LocalDate.parse("2026-03-01"), LocalDate.parse("2026-04-02"), n("14"), n("15"));
        assertTrue(s.contains("INV-9") && s.contains("14.00%") && s.contains("15.00%") && s.contains("2026-03-01") && s.contains("s67A"));
    }
}
