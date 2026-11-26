package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ReviewerRulesTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    @Test void noReviewerAssignedLeavesTheOldRuleToApply() { assertNull(ReviewerRules.approvalProblem(null, a, false)); }
    @Test void theReviewerMayApprove() { assertNull(ReviewerRules.approvalProblem(a, a, false)); }
    @Test void someoneElseMayNot() { assertNotNull(ReviewerRules.approvalProblem(a, b, false)); }
    @Test void anAdministratorMay() { assertNull(ReviewerRules.approvalProblem(a, b, true)); }
}
