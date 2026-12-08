package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WorkOrderApprovalRulesTest {
    private static final BigDecimal LIMIT = new BigDecimal("5000");
    private final UUID me = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();

    @Test
    void someoneElseMayAlwaysApprove() {
        assertThat(WorkOrderApprovalRules.problem(me, other, new BigDecimal("80000"), LIMIT)).isNull();
    }

    @Test
    void youMayApproveSmallJobsYouRaised() {
        assertThat(WorkOrderApprovalRules.problem(me, me, new BigDecimal("5000"), LIMIT)).isNull();
        assertThat(WorkOrderApprovalRules.problem(me, me, new BigDecimal("1200.50"), LIMIT)).isNull();
    }

    @Test
    void youMayNotApproveABigJobYouRaised() {
        assertThat(WorkOrderApprovalRules.problem(me, me, new BigDecimal("80000"), LIMIT)).contains("R80000.00").contains("R5000.00").contains("someone else");
        assertThat(WorkOrderApprovalRules.problem(me, me, new BigDecimal("5000.01"), LIMIT)).isNotNull();
    }

    @Test
    void aLimitOfZeroBlocksAllSelfApproval() {
        assertThat(WorkOrderApprovalRules.problem(me, me, new BigDecimal("100"), BigDecimal.ZERO)).isNotNull();
    }

    @Test
    void unknownRequesterIsNotBlocked() {
        assertThat(WorkOrderApprovalRules.problem(null, me, new BigDecimal("80000"), LIMIT)).isNull();
    }
}
