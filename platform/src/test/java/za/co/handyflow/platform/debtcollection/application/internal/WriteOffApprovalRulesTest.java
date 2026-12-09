package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class WriteOffApprovalRulesTest {

    private static final BigDecimal OWED = new BigDecimal("1000.00");

    @Test
    void aValidRequestHasNoProblem() {
        assertNull(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, new BigDecimal("400.00"), OWED, "Debtor untraceable"));
        assertNull(WriteOffApprovalRules.requestProblem(CaseStatus.DISPUTED, OWED, OWED, "Settled for nothing"));
    }

    @Test
    void finishedCasesCannotBeWrittenOff() {
        assertNotNull(WriteOffApprovalRules.requestProblem(CaseStatus.CLOSED, BigDecimal.TEN, OWED, "Debtor untraceable"));
        assertNotNull(WriteOffApprovalRules.requestProblem(CaseStatus.WRITTEN_OFF, BigDecimal.TEN, OWED, "Debtor untraceable"));
    }

    @Test
    void amountMustBePositiveWithinWhatIsOwedAndTwoDecimals() {
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, BigDecimal.ZERO, OWED, "Debtor untraceable").contains("more than zero"));
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, null, OWED, "Debtor untraceable").contains("more than zero"));
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, new BigDecimal("1000.01"), OWED, "Debtor untraceable").contains("more than the amount outstanding"));
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, new BigDecimal("10.005"), OWED, "Debtor untraceable").contains("two decimals"));
    }

    @Test
    void aReasonIsRequired() {
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, BigDecimal.TEN, OWED, "  ab ").contains("reason"));
        assertTrue(WriteOffApprovalRules.requestProblem(CaseStatus.OPEN, BigDecimal.TEN, OWED, null).contains("reason"));
    }

    @Test
    void approvalIsCheckedAgainstTheCaseAsItIsNow() {
        assertNull(WriteOffApprovalRules.approvalProblem("PENDING", CaseStatus.OPEN, new BigDecimal("400"), OWED));
        assertTrue(WriteOffApprovalRules.approvalProblem("APPROVED", CaseStatus.OPEN, BigDecimal.TEN, OWED).contains("already APPROVED"));
        assertTrue(WriteOffApprovalRules.approvalProblem("PENDING", CaseStatus.CLOSED, BigDecimal.TEN, OWED).contains("closed or written off"));
        assertTrue(WriteOffApprovalRules.approvalProblem("PENDING", CaseStatus.OPEN, new BigDecimal("600"), new BigDecimal("500")).contains("owes less"));
    }

    @Test
    void decliningNeedsAReasonAndAPendingRequest() {
        assertNull(WriteOffApprovalRules.rejectProblem("PENDING", "Debtor has now paid"));
        assertTrue(WriteOffApprovalRules.rejectProblem("PENDING", "no").contains("reason"));
        assertTrue(WriteOffApprovalRules.rejectProblem("REJECTED", "Debtor has now paid").contains("already REJECTED"));
    }
}
