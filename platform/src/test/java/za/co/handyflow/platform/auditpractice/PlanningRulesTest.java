package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.PlanningRules;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanningRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void materialityNeedsEveryInputAndAReason() {
        assertNull(PlanningRules.materialityProblem("REVENUE", d("1000000"), d("1"), d("75"), d("5"), "Stable revenue"));
        assertNotNull(PlanningRules.materialityProblem("OTHER2", d("1000000"), d("1"), d("75"), d("5"), "x"));
        assertNotNull(PlanningRules.materialityProblem("REVENUE", d("0"), d("1"), d("75"), d("5"), "x"));
        assertNotNull(PlanningRules.materialityProblem("REVENUE", d("10"), d("0"), d("75"), d("5"), "x"));
        assertNotNull(PlanningRules.materialityProblem("REVENUE", d("10"), d("1"), d("101"), d("5"), "x"));
        assertNotNull(PlanningRules.materialityProblem("REVENUE", d("10"), d("1"), d("75"), d("5"), " "));
    }

    @Test
    void materialityIsComputedAndRoundedToCents() {
        PlanningRules.Computed c = PlanningRules.compute(d("1234567.89"), d("1.5"), d("75"), d("5"));
        assertEquals(0, d("18518.52").compareTo(c.overall()));
        assertEquals(0, d("13888.89").compareTo(c.performance()));
        assertEquals(0, d("925.93").compareTo(c.trivial()));
    }

    @Test
    void aSecondPersonWithAnApprovingRoleApprovesOnce() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertNotNull(PlanningRules.materialityApprovalProblem(false, a, a, List.of("ENGAGEMENT_PARTNER")));
        assertNotNull(PlanningRules.materialityApprovalProblem(false, a, b, List.of("AUDIT_ASSISTANT")));
        assertNotNull(PlanningRules.materialityApprovalProblem(true, a, b, List.of("ENGAGEMENT_PARTNER")));
        assertNull(PlanningRules.materialityApprovalProblem(false, a, b, List.of("ENGAGEMENT_PARTNER")));
    }

    @Test
    void suggestedRatingIsTheHigherOfTheTwo() {
        assertEquals("HIGH", PlanningRules.suggested("HIGH", "LOW"));
        assertEquals("MEDIUM", PlanningRules.suggested("LOW", "MEDIUM"));
        assertEquals("LOW", PlanningRules.suggested("LOW", "LOW"));
        assertEquals("MEDIUM", PlanningRules.effective("LOW", "MEDIUM", null));
        assertEquals("HIGH", PlanningRules.effective("LOW", "MEDIUM", "HIGH"));
    }

    @Test
    void anOverrideNeedsItsReason() {
        assertNull(PlanningRules.riskProblem("Revenue", "CUT_OFF", "HIGH", "LOW", null, null, null));
        assertNull(PlanningRules.riskProblem("Revenue", null, "HIGH", "LOW", "HIGH", null, null));
        assertNotNull(PlanningRules.riskProblem("Revenue", null, "HIGH", "LOW", "MEDIUM", null, null));
        assertNotNull(PlanningRules.riskProblem("Revenue", null, "HIGH", "LOW", "MEDIUM", "  ", null));
        assertNull(PlanningRules.riskProblem("Revenue", null, "HIGH", "LOW", "MEDIUM", "Strong controls tested last year", null));
        assertNotNull(PlanningRules.riskProblem("", null, "HIGH", "LOW", null, null, null));
        assertNotNull(PlanningRules.riskProblem("Revenue", "NOPE", "HIGH", "LOW", null, null, null));
        assertNotNull(PlanningRules.riskProblem("Revenue", null, "EXTREME", "LOW", null, null, null));
    }

    @Test
    void planningRecordsAreEditableOnlyWhileTheWorkIsOpen() {
        assertNull(PlanningRules.editableProblem("PLANNING"));
        assertNull(PlanningRules.editableProblem("FIELDWORK"));
        assertNotNull(PlanningRules.editableProblem("COMPLETED"));
        assertNotNull(PlanningRules.editableProblem("PROPOSAL"));
    }
}
