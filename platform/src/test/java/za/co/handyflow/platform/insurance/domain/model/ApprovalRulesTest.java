package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ApprovalRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void lowering_is_only_a_real_decrease() {
        assertTrue(ApprovalRules.lowersSum(d("1000"), d("999.99")));
        assertFalse(ApprovalRules.lowersSum(d("1000"), d("1000.00")));
        assertFalse(ApprovalRules.lowersSum(d("1000"), d("2000")));
        assertFalse(ApprovalRules.lowersSum(null, d("5")));
        assertFalse(ApprovalRules.lowersSum(d("5"), null));
    }

    @Test void cancel_needs_a_reason() {
        assertNotNull(ApprovalRules.requestProblem("CANCEL", " ", null, null));
        assertNotNull(ApprovalRules.requestProblem("CANCEL", "ab", null, null));
        assertNull(ApprovalRules.requestProblem("CANCEL", "Sold the vehicle", null, null));
    }

    @Test void lower_sum_must_be_lower_and_not_negative() {
        assertNotNull(ApprovalRules.requestProblem("LOWER_SUM", null, d("100"), null));
        assertNotNull(ApprovalRules.requestProblem("LOWER_SUM", null, d("100"), d("-1")));
        assertNotNull(ApprovalRules.requestProblem("LOWER_SUM", null, d("100"), d("100")));
        assertNull(ApprovalRules.requestProblem("LOWER_SUM", null, d("100"), d("90")));
        assertNotNull(ApprovalRules.requestProblem("OTHER", null, d("100"), d("90")));
    }

    @Test void only_pending_can_be_decided() {
        assertNull(ApprovalRules.decisionProblem("PENDING"));
        assertEquals("This request has already been approved.", ApprovalRules.decisionProblem("APPROVED"));
        assertNotNull(ApprovalRules.decisionProblem(null));
    }

    @Test void refusing_needs_a_note() {
        assertNotNull(ApprovalRules.rejectProblem(null));
        assertNotNull(ApprovalRules.rejectProblem(" x "));
        assertNull(ApprovalRules.rejectProblem("Too low for replacement cost"));
    }

    @Test void summary_reads_plainly() {
        assertEquals("Cancel the policy", ApprovalRules.summary("CANCEL", null, null));
        assertEquals("Lower the sum insured from R1000.00 to R900.00", ApprovalRules.summary("LOWER_SUM", d("1000"), d("900")));
    }
}
