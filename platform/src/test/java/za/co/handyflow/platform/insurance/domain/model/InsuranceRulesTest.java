package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class InsuranceRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final LocalDate S = LocalDate.of(2026, 1, 1), E = LocalDate.of(2026, 12, 31);

    private static String check(String line, String type, String freq, String prem, String sum, String exc, LocalDate s, LocalDate e) {
        return InsuranceRules.problem(line, type, freq, prem == null ? null : new BigDecimal(prem), sum == null ? null : new BigDecimal(sum), exc == null ? null : new BigDecimal(exc), s, e);
    }

    @Test void goodPolicyHasNoProblem() { assertNull(check("MOTOR", "VEHICLE", "MONTHLY", "850.00", "250000", "5000", S, E)); }
    @Test void negativePremiumRefused() { assertNotNull(check("MOTOR", null, "MONTHLY", "-1", null, null, S, E)); }
    @Test void negativeSumAndExcessRefused() {
        assertNotNull(check("MOTOR", null, "MONTHLY", "1", "-5", null, S, E));
        assertNotNull(check("MOTOR", null, "MONTHLY", "1", null, "-5", S, E));
    }
    @Test void unknownCoverFrequencyAndAssetTypeRefused() {
        assertNotNull(check("PETS", null, "MONTHLY", "1", null, null, S, E));
        assertNotNull(check("MOTOR", null, "WEEKLY", "1", null, null, S, E));
        assertNotNull(check("MOTOR", "BOAT", "MONTHLY", "1", null, null, S, E));
    }
    @Test void endBeforeOrOnStartRefused() {
        assertNotNull(check("MOTOR", null, "MONTHLY", "1", null, null, E, S));
        assertNotNull(check("MOTOR", null, "MONTHLY", "1", null, null, S, S));
    }
    @Test void zeroPremiumAllowed() { assertNull(check("OTHER", null, "ANNUAL", "0", null, null, S, E)); }

    @Test void coverRunsThroughItsLastDay() {
        assertFalse(InsuranceRules.isExpired(TODAY, TODAY));            // ends today: still covered
        assertTrue(InsuranceRules.isExpired(TODAY.minusDays(1), TODAY));
        assertFalse(InsuranceRules.isExpired(TODAY.plusDays(1), TODAY));
    }
    @Test void futureStartIsScheduled() {
        assertEquals("SCHEDULED", InsuranceRules.statusForStart(TODAY.plusDays(1), TODAY));
        assertEquals("ACTIVE", InsuranceRules.statusForStart(TODAY, TODAY));
        assertEquals("ACTIVE", InsuranceRules.statusForStart(TODAY.minusDays(30), TODAY));
    }

    @Test void remindersGoOutOncePerStage() {
        assertNull(InsuranceRules.reminderStageDue(TODAY.plusDays(61), TODAY, null));       // too early
        assertEquals(60, InsuranceRules.reminderStageDue(TODAY.plusDays(60), TODAY, null));
        assertNull(InsuranceRules.reminderStageDue(TODAY.plusDays(59), TODAY, 60));         // same stage: already sent
        assertEquals(30, InsuranceRules.reminderStageDue(TODAY.plusDays(30), TODAY, 60));
        assertEquals(14, InsuranceRules.reminderStageDue(TODAY.plusDays(14), TODAY, 30));
        assertEquals(7, InsuranceRules.reminderStageDue(TODAY.plusDays(7), TODAY, 14));
        assertEquals(1, InsuranceRules.reminderStageDue(TODAY.plusDays(1), TODAY, 7));
        assertEquals(1, InsuranceRules.reminderStageDue(TODAY, TODAY, 7));                  // last day of cover
        assertNull(InsuranceRules.reminderStageDue(TODAY, TODAY, 1));
        assertNull(InsuranceRules.reminderStageDue(TODAY.minusDays(1), TODAY, null));       // already over
    }
    @Test void aPolicyAddedLateSendsOnlyTheStageItIsIn() {
        assertEquals(7, InsuranceRules.reminderStageDue(TODAY.plusDays(5), TODAY, null));   // 5 days left: the 7-day stage, not 60/30/14 as well
        assertNull(InsuranceRules.reminderStageDue(TODAY.plusDays(4), TODAY, 7));
    }
    @Test void thirtyDaysInTheWindowIsAboutFiveEmailsNotThirty() {
        Integer last = null; int sent = 0;
        for (int d = 60; d >= 0; d--) {
            Integer st = InsuranceRules.reminderStageDue(TODAY.plusDays(d), TODAY, last);
            if (st != null) { sent++; last = st; }
        }
        assertEquals(5, sent);
    }
    @Test void daysLeftWording() {
        assertEquals("tomorrow", InsuranceRules.daysLeftText(TODAY.plusDays(1), TODAY));
        assertEquals("in 14 days", InsuranceRules.daysLeftText(TODAY.plusDays(14), TODAY));
        assertTrue(InsuranceRules.daysLeftText(TODAY, TODAY).startsWith("today"));
    }

    @Test void yearlyPremiumFromThePaymentAmount() {
        assertEquals(0, new BigDecimal("1200.00").compareTo(InsuranceRules.annualPremium(new BigDecimal("100"), "MONTHLY")));
        assertEquals(0, new BigDecimal("400").compareTo(InsuranceRules.annualPremium(new BigDecimal("100"), "QUARTERLY")));
        assertEquals(0, new BigDecimal("100").compareTo(InsuranceRules.annualPremium(new BigDecimal("100"), "ANNUAL")));
        assertEquals(0, BigDecimal.ZERO.compareTo(InsuranceRules.annualPremium(null, "MONTHLY")));
    }
}
