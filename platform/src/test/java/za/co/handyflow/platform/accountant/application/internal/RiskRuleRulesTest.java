package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class RiskRuleRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    private static Map<String, Integer> points() { return new HashMap<>(ClientRiskRules.DEFAULTS.points()); }

    @Test void validProposalHasNoProblem() {
        assertNull(RiskRuleRules.proposeProblem(TODAY, "Raise PEP weights", points(), 3, 6, ""));
    }
    @Test void proposalChecks() {
        assertNotNull(RiskRuleRules.proposeProblem(null, "x", points(), 3, 6, ""));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, " ", points(), 3, 6, ""));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x".repeat(301), points(), 3, 6, ""));
        var missing = points(); missing.remove("NO_ADDRESS");
        assertTrue(RiskRuleRules.proposeProblem(TODAY, "x", missing, 3, 6, "").contains("NO_ADDRESS"));
        var big = points(); big.put("NO_ADDRESS", 11);
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", big, 3, 6, ""));
        var neg = points(); neg.put("NO_ADDRESS", -1);
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", neg, 3, 6, ""));
        var extra = points(); extra.put("MADE_UP", 1);
        assertTrue(RiskRuleRules.proposeProblem(TODAY, "x", extra, 3, 6, "").contains("MADE_UP"));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", points(), 0, 6, ""));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", points(), 6, 6, ""));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", points(), null, 6, ""));
    }
    @Test void countryListChecks() {
        assertNull(RiskRuleRules.proposeProblem(TODAY, "x", points(), 3, 6, "ir, KP"));
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", points(), 3, 6, "IRN"));
        var p = points(); p.put("HIGH_RISK_COUNTRY", 3);
        assertNotNull(RiskRuleRules.proposeProblem(TODAY, "x", p, 3, 6, ""));       // points but no countries
        assertNull(RiskRuleRules.proposeProblem(TODAY, "x", p, 3, 6, "IR"));
        assertEquals(Set.of("IR", "KP"), RiskRuleRules.parseCountries("ir, KP"));
        assertNull(RiskRuleRules.parseCountries("ZA,,GB"));
        assertEquals("GB,ZA", RiskRuleRules.countriesText(Set.of("ZA", "GB")));
    }
    @Test void cannotApproveWithoutNamedOfficer() {
        assertTrue(RiskRuleRules.approvalProblem("SUBMITTED", null, null, A, B, TODAY, TODAY).contains("No compliance officer"));
        assertTrue(RiskRuleRules.approvalProblem("SUBMITTED", "  ", null, A, B, TODAY, TODAY).contains("No compliance officer"));
    }
    @Test void approvalNeedsSecondPersonAndSubmittedState() {
        assertNull(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", null, A, B, TODAY, TODAY));
        assertNotNull(RiskRuleRules.approvalProblem("DRAFT", "Nomsa", null, A, B, TODAY, TODAY));
        assertTrue(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", null, A, A, TODAY, TODAY).contains("different person"));
        assertNotNull(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", null, A, B, TODAY.plusDays(1), TODAY));
        assertNotNull(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", null, A, B, null, TODAY));
    }
    @Test void namedOfficerUserIsTheOnlyApprover() {
        assertNull(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", B, A, B, TODAY, TODAY));
        assertTrue(RiskRuleRules.approvalProblem("SUBMITTED", "Nomsa", B, A, C, TODAY, TODAY).contains("Only the named compliance officer"));
    }
    @Test void officerChecks() {
        assertNull(RiskRuleRules.officerProblem("Nomsa Dlamini", "Appointed 1 Dec 2026"));
        assertNotNull(RiskRuleRules.officerProblem("", null));
        assertNotNull(RiskRuleRules.officerProblem("x".repeat(151), null));
    }
    @Test void activeSetIsLatestApprovedInForce() {
        var s1 = new RiskRuleRules.Set_(UUID.randomUUID(), 1, "APPROVED", LocalDate.of(2026, 1, 1));
        var s2 = new RiskRuleRules.Set_(UUID.randomUUID(), 2, "APPROVED", LocalDate.of(2026, 11, 1));
        var s3 = new RiskRuleRules.Set_(UUID.randomUUID(), 3, "APPROVED", LocalDate.of(2027, 1, 1));   // future
        var s4 = new RiskRuleRules.Set_(UUID.randomUUID(), 4, "SUBMITTED", LocalDate.of(2026, 11, 20)); // not approved
        assertEquals(2, RiskRuleRules.activeOn(List.of(s1, s2, s3, s4), TODAY).version());
        assertEquals(RiskRuleRules.APPROVED, RiskRuleRules.state(List.of(s1), TODAY));
        assertEquals(RiskRuleRules.PENDING, RiskRuleRules.state(List.of(s3, s4), TODAY));
        assertEquals(RiskRuleRules.PENDING, RiskRuleRules.state(List.of(), TODAY));
    }
    @Test void outOfDate() {
        assertFalse(RiskRuleRules.outOfDate(null, false, null));   // built-in then, built-in now
        assertFalse(RiskRuleRules.outOfDate(2, true, 2));
        assertTrue(RiskRuleRules.outOfDate(null, false, 2));       // approved rules arrived since
        assertTrue(RiskRuleRules.outOfDate(1, true, 2));
        assertTrue(RiskRuleRules.outOfDate(2, true, null));
    }
}
