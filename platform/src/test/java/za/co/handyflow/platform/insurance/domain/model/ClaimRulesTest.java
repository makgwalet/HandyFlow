package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurance.domain.model.ClaimRules.Record;
import za.co.handyflow.platform.insurance.domain.model.ClaimRules.Step;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ClaimRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final Step NONE = new Step(null, null, null, null, null, null, null, null, null);
    private static Step amount(String sub, String appr, String reason, String note) {
        return new Step(null, null, sub == null ? null : d(sub), appr == null ? null : d(appr), null, null, null, reason, note);
    }

    @Test void theNormalPathIsAllowed() {
        String[] path = {"DRAFT", "REPORTED", "UNDER_REVIEW", "READY_TO_SUBMIT", "SUBMITTED", "ACKNOWLEDGED", "ASSESSMENT", "DECISION_PENDING", "APPROVED", "SETTLED", "CLOSED"};
        for (int i = 0; i + 1 < path.length; i++) assertTrue(ClaimRules.canMove(path[i], path[i + 1]));
    }
    @Test void stepsCannotBeSkippedBackwardsOrSideways() {
        assertFalse(ClaimRules.canMove("DRAFT", "SUBMITTED"));
        assertFalse(ClaimRules.canMove("SUBMITTED", "REPORTED"));
        assertFalse(ClaimRules.canMove("SETTLED", "APPROVED"));
        assertFalse(ClaimRules.canMove("REJECTED", "SETTLED"));
        assertFalse(ClaimRules.canMove("CLOSED", "SETTLED"));
    }
    @Test void aRejectedClaimNeverDisappears() {
        assertTrue(ClaimRules.canMove("REJECTED", "DISPUTED"));
        assertTrue(ClaimRules.canMove("REJECTED", "CLOSED"));
        assertTrue(ClaimRules.canMove("DECISION_PENDING", "WITHDRAWN"));
        assertTrue(ClaimRules.canMove("WITHDRAWN", "REOPENED"));
        assertTrue(ClaimRules.canMove("CLOSED", "REOPENED"));
        assertTrue(ClaimRules.canMove("REOPENED", "SUBMITTED"));
    }
    @Test void aDisputeCanEndInAnyDecision() {
        for (String to : new String[]{"APPROVED", "PARTIALLY_APPROVED", "REJECTED"}) assertTrue(ClaimRules.canMove("DISPUTED", to));
    }
    @Test void unknownStatusRefused() { assertNotNull(ClaimRules.problem("DRAFT", "NOPE", NONE, new Record(null, null, null))); }

    @Test void submittingNeedsTheAmountClaimed() {
        Record r = new Record(null, null, null);
        assertNotNull(ClaimRules.problem("READY_TO_SUBMIT", "SUBMITTED", NONE, r));
        assertNotNull(ClaimRules.problem("READY_TO_SUBMIT", "SUBMITTED", amount("0", null, null, null), r));
        assertNull(ClaimRules.problem("READY_TO_SUBMIT", "SUBMITTED", amount("12000", null, null, null), r));
    }
    @Test void acknowledgingNeedsTheInsurersReference() {
        assertNotNull(ClaimRules.problem("SUBMITTED", "ACKNOWLEDGED", NONE, new Record(null, null, null)));
        assertNull(ClaimRules.problem("SUBMITTED", "ACKNOWLEDGED", NONE, new Record("CLM-77", null, null)));
        assertNull(ClaimRules.problem("SUBMITTED", "ACKNOWLEDGED", new Step("CLM-77", null, null, null, null, null, null, null, null), new Record(null, null, null)));
    }
    @Test void decisionsNeedTheirFacts() {
        Record r = new Record("X", d("10000"), null);
        assertNotNull(ClaimRules.problem("DECISION_PENDING", "APPROVED", NONE, r));
        assertNull(ClaimRules.problem("DECISION_PENDING", "APPROVED", amount(null, "10000", null, null), r));
        assertNotNull(ClaimRules.problem("DECISION_PENDING", "PARTIALLY_APPROVED", amount(null, "10000", "x", null), r));   // not less than claimed
        assertNotNull(ClaimRules.problem("DECISION_PENDING", "PARTIALLY_APPROVED", amount(null, "6000", null, null), r));   // no reason
        assertNull(ClaimRules.problem("DECISION_PENDING", "PARTIALLY_APPROVED", amount(null, "6000", "Wear and tear", null), r));
        assertNotNull(ClaimRules.problem("DECISION_PENDING", "REJECTED", NONE, r));
        assertNull(ClaimRules.problem("DECISION_PENDING", "REJECTED", amount(null, null, "Excluded peril", null), r));
    }
    @Test void settlingNeedsAnApprovalOnRecord() {
        assertNotNull(ClaimRules.problem("APPROVED", "SETTLED", NONE, new Record("X", d("10"), null)));
        assertNull(ClaimRules.problem("APPROVED", "SETTLED", NONE, new Record("X", d("10"), d("9"))));
    }
    @Test void closingWithdrawingAndReopeningNeedAWord() {
        Record r = new Record("X", null, null);
        assertNotNull(ClaimRules.problem("SETTLED", "CLOSED", NONE, r));
        assertNull(ClaimRules.problem("SETTLED", "CLOSED", amount(null, null, null, "Paid and filed"), r));
        assertNotNull(ClaimRules.problem("DRAFT", "WITHDRAWN", NONE, r));
        assertNotNull(ClaimRules.problem("CLOSED", "REOPENED", NONE, r));
        assertNull(ClaimRules.problem("CLOSED", "REOPENED", amount(null, null, "New evidence", null), r));
    }

    @Test void excessComesOffTheApprovedAmount() {
        assertEquals(0, d("8500").compareTo(ClaimRules.netSettlement(d("10000"), d("1500"))));
        assertEquals(0, d("10000").compareTo(ClaimRules.netSettlement(d("10000"), null)));
        assertEquals(0, BigDecimal.ZERO.compareTo(ClaimRules.netSettlement(d("1000"), d("5000"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(ClaimRules.netSettlement(null, d("5000"))));
    }
    @Test void reserveIsWhatIsStillUncertain() {
        assertEquals(0, d("20000").compareTo(ClaimRules.reserve("REPORTED", d("20000"), null, null)));
        assertEquals(0, d("18000").compareTo(ClaimRules.reserve("SUBMITTED", d("20000"), d("18000"), null)));
        assertEquals(0, d("15000").compareTo(ClaimRules.reserve("APPROVED", d("20000"), d("18000"), d("15000"))));
        for (String s : new String[]{"SETTLED", "CLOSED", "WITHDRAWN", "REJECTED"}) assertEquals(0, BigDecimal.ZERO.compareTo(ClaimRules.reserve(s, d("1"), d("1"), d("1"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(ClaimRules.reserve("DRAFT", null, null, null)));
    }
    @Test void attentionFlagsAreForPeopleToCheck() {
        assertEquals("SUBMIT_OVERDUE", ClaimRules.attention("REPORTED", TODAY.minusDays(1), null, TODAY));
        assertEquals("SUBMIT_SOON", ClaimRules.attention("READY_TO_SUBMIT", TODAY.plusDays(3), null, TODAY));
        assertEquals("NONE", ClaimRules.attention("READY_TO_SUBMIT", TODAY.plusDays(4), null, TODAY));
        assertEquals("NONE", ClaimRules.attention("SUBMITTED", TODAY.minusDays(10), null, TODAY));   // already sent: the submission deadline no longer matters
        assertEquals("ACTION_DUE", ClaimRules.attention("ASSESSMENT", null, TODAY, TODAY));
        assertEquals("NONE", ClaimRules.attention("ASSESSMENT", null, TODAY.plusDays(1), TODAY));
        assertEquals("NONE", ClaimRules.attention("CLOSED", TODAY.minusDays(10), TODAY.minusDays(1), TODAY));
    }
}
