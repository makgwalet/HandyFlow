package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class SettlementRulesTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    static BigDecimal d(String s) { return new BigDecimal(s); }
    static String req(CaseStatus st, String out, String off, LocalDate until, String reason) { return SettlementRules.requestProblem(st, d(out), off == null ? null : d(off), until, TODAY, reason); }

    @Test void aSensibleOfferPasses() { assertNull(req(CaseStatus.OPEN, "1000", "700", TODAY.plusDays(14), "Debtor lost job")); }
    @Test void finishedCasesAreRefused() {
        assertNotNull(req(CaseStatus.SETTLED, "1000", "700", TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.WRITTEN_OFF, "1000", "700", TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.CLOSED, "1000", "700", TODAY, "Debtor lost job"));
    }
    @Test void mustBeLessThanOutstanding() { assertTrue(req(CaseStatus.OPEN, "1000", "1000", TODAY, "Debtor lost job").contains("less than")); assertNotNull(req(CaseStatus.OPEN, "1000", "1200", TODAY, "Debtor lost job")); }
    @Test void amountChecks() { assertNotNull(req(CaseStatus.OPEN, "1000", null, TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.OPEN, "1000", "0", TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.OPEN, "1000", "700.555", TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.OPEN, "0", "700", TODAY, "Debtor lost job")); }
    @Test void dateChecks() { assertNotNull(req(CaseStatus.OPEN, "1000", "700", null, "Debtor lost job")); assertNotNull(req(CaseStatus.OPEN, "1000", "700", TODAY.minusDays(1), "Debtor lost job")); assertNull(req(CaseStatus.OPEN, "1000", "700", TODAY, "Debtor lost job")); assertNotNull(req(CaseStatus.OPEN, "1000", "700", TODAY.plusDays(366), "Debtor lost job")); }
    @Test void needsAReason() { assertNotNull(req(CaseStatus.OPEN, "1000", "700", TODAY, "  ")); assertNotNull(req(CaseStatus.OPEN, "1000", "700", TODAY, "no")); }
    @Test void approvalIsCheckedAgain() {
        assertNull(SettlementRules.approvalProblem("PENDING", CaseStatus.OPEN, TODAY, TODAY));
        assertNotNull(SettlementRules.approvalProblem("APPROVED", CaseStatus.OPEN, TODAY, TODAY));
        assertNotNull(SettlementRules.approvalProblem("PENDING", CaseStatus.CLOSED, TODAY, TODAY));
        assertNotNull(SettlementRules.approvalProblem("PENDING", CaseStatus.OPEN, TODAY.minusDays(1), TODAY));
    }
    @Test void decliningNeedsAReasonAndAWaitingOffer() { assertNull(SettlementRules.rejectProblem("PENDING", "Too low")); assertNotNull(SettlementRules.rejectProblem("PENDING", "x")); assertNotNull(SettlementRules.rejectProblem("APPROVED", "Too low")); }
    @Test void onlyApprovedCanBeClosed() { assertNull(SettlementRules.closeProblem("APPROVED")); assertNotNull(SettlementRules.closeProblem("PENDING")); assertNotNull(SettlementRules.closeProblem("CLOSED")); }
    @Test void discountPercent() { assertEquals(d("30.0"), SettlementRules.discountPercent(d("1000"), d("700"))); assertEquals(d("33.3"), SettlementRules.discountPercent(d("900"), d("600"))); assertEquals(BigDecimal.ZERO, SettlementRules.discountPercent(null, d("1"))); }
    @Test void progress() {
        assertEquals(SettlementRules.Progress.WAITING, SettlementRules.progress("PENDING", d("700"), null, TODAY, TODAY));
        assertEquals(SettlementRules.Progress.OPEN, SettlementRules.progress("APPROVED", d("700"), d("100"), TODAY, TODAY));
        assertEquals(SettlementRules.Progress.MET, SettlementRules.progress("APPROVED", d("700"), d("700"), TODAY.minusDays(5), TODAY));
        assertEquals(SettlementRules.Progress.EXPIRED, SettlementRules.progress("APPROVED", d("700"), d("100"), TODAY.minusDays(1), TODAY));
        assertEquals(SettlementRules.Progress.WAITING, SettlementRules.progress("CLOSED", d("700"), d("700"), TODAY, TODAY));
    }
    @Test void stillToPayNeverNegative() { assertEquals(d("600"), SettlementRules.stillToPay(d("700"), d("100"))); assertEquals(BigDecimal.ZERO, SettlementRules.stillToPay(d("700"), d("900"))); assertEquals(d("700"), SettlementRules.stillToPay(d("700"), null)); }
}
