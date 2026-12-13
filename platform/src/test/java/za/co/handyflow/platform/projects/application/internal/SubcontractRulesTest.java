package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SubcontractRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static void eq(String expected, BigDecimal actual) { assertEquals(0, d(expected).compareTo(actual)); }

    @Test void orderTotalIsTheSumOfItsLines() {
        eq("1500.50", SubcontractRules.total(List.of(d("1000"), d("500.5"))));
        eq("0", SubcontractRules.total(List.of()));
    }

    @Test void onlyAnIssuedOrderCommitsAndBilledPartIsReleased() {
        eq("0", SubcontractRules.desiredCommitment("DRAFT", d("1000"), null));
        eq("1000", SubcontractRules.desiredCommitment("ISSUED", d("1000"), null));
        eq("600", SubcontractRules.desiredCommitment("ISSUED", d("1000"), d("400")));
        eq("0", SubcontractRules.desiredCommitment("ISSUED", d("1000"), d("1200")));
        eq("0", SubcontractRules.desiredCommitment("CANCELLED", d("1000"), null));
    }

    @Test void deltaIsTheStepFromWhatIsCommitted() {
        eq("1000", SubcontractRules.delta(null, d("1000")));
        eq("-1000", SubcontractRules.delta(d("1000"), d("0")));
    }

    @Test void issueNeedsLinesBudgetLineActiveSupplierAndComplianceOrAReason() {
        assertNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), true, true, false, null));
        assertNotNull(SubcontractRules.issueProblem("ISSUED", 2, d("1000"), true, true, false, null));
        assertNotNull(SubcontractRules.issueProblem("DRAFT", 0, d("0"), true, true, false, null));
        assertNotNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), false, true, false, null));
        assertNotNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), true, false, false, null));
        assertNotNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), true, true, true, null));
        assertNotNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), true, true, true, "  "));
        assertNull(SubcontractRules.issueProblem("DRAFT", 2, d("1000"), true, true, true, "Renewal letter in the post"));
    }

    @Test void retentionIsAPercentage() {
        assertNull(SubcontractRules.retentionProblem(d("10")));
        assertNull(SubcontractRules.retentionProblem(null));
        assertNotNull(SubcontractRules.retentionProblem(d("101")));
        assertNotNull(SubcontractRules.retentionProblem(d("-1")));
    }

    @Test void onlyDraftOrdersAreEditableAndCompletedOnesCannotBeCancelled() {
        assertTrue(SubcontractRules.editable("DRAFT"));
        assertFalse(SubcontractRules.editable("ISSUED"));
        assertNull(SubcontractRules.cancelProblem("ISSUED"));
        assertNotNull(SubcontractRules.cancelProblem("COMPLETE"));
        assertNotNull(SubcontractRules.cancelProblem("CANCELLED"));
    }

    @Test void completeKeepsOnlyRetention() {
        assertEquals(new java.math.BigDecimal("30.00"), SubcontractRules.desiredCommitment("COMPLETE", new java.math.BigDecimal("1000"), new java.math.BigDecimal("500"), new java.math.BigDecimal("30")));
        assertEquals(new java.math.BigDecimal("500.00"), SubcontractRules.desiredCommitment("ISSUED", new java.math.BigDecimal("1000"), new java.math.BigDecimal("500"), new java.math.BigDecimal("30")));
        assertNull(SubcontractRules.completeProblem("ISSUED", false));
        assertNotNull(SubcontractRules.completeProblem("ISSUED", true));
        assertNotNull(SubcontractRules.completeProblem("DRAFT", false));
        assertNotNull(SubcontractRules.completeProblem("COMPLETE", false));
    }
}
