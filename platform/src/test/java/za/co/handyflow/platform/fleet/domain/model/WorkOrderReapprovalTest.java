package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkOrderReapprovalTest {

    private static final BigDecimal TEN = BigDecimal.TEN;

    private static WorkOrder approvedOrder(String quote) {
        WorkOrder w = WorkOrder.create(TenantId.of(UUID.randomUUID()), "WO-2026-0001", UUID.randomUUID(), null, null,
                WorkOrderType.REPAIR, "Brakes", null, WorkOrderPriority.NORMAL, null, "Workshop", null, null, null, UUID.randomUUID());
        w.recordQuotation(new BigDecimal(quote), null, "Q-1", LocalDate.now(), LocalDate.now().plusDays(7), null);
        w.approve(UUID.randomUUID(), null);
        return w;
    }

    // ── the margin rule ──────────────────────────────────────────────────────

    @Test
    void costWithinTheMarginIsFine() {
        assertThat(WorkOrderApprovalRules.overrunProblem(new BigDecimal("10000"), new BigDecimal("11000"), TEN)).isNull();
        assertThat(WorkOrderApprovalRules.overrunProblem(new BigDecimal("10000"), new BigDecimal("500"), TEN)).isNull();
    }

    @Test
    void costOverTheMarginIsRefusedWithAClearMessage() {
        String p = WorkOrderApprovalRules.overrunProblem(new BigDecimal("10000"), new BigDecimal("11000.01"), TEN);
        assertThat(p).contains("R11000.01").contains("R10000.00").contains("10%").contains("R11000.00").contains("Revise the quotation");
    }

    @Test
    void zeroMarginHoldsCostToTheQuote() {
        assertThat(WorkOrderApprovalRules.overrunProblem(new BigDecimal("10000"), new BigDecimal("10000"), BigDecimal.ZERO)).isNull();
        assertThat(WorkOrderApprovalRules.overrunProblem(new BigDecimal("10000"), new BigDecimal("10000.01"), BigDecimal.ZERO)).isNotNull();
    }

    @Test
    void noQuotationMeansNothingToHoldTheCostTo() {
        assertThat(WorkOrderApprovalRules.overrunProblem(null, new BigDecimal("99999"), TEN)).isNull();
    }

    // ── the re-approval flow on the order ────────────────────────────────────

    @Test
    void revisingClearsTheApprovalAndKeepsTheStatus() {
        WorkOrder w = approvedOrder("10000");
        assertThat(w.isAwaitingReapproval()).isFalse();
        w.reviseApprovedQuotation(new BigDecimal("15000"), null, "Q-2", LocalDate.now(), "extra parts");
        assertThat(w.isAwaitingReapproval()).isTrue();
        assertThat(w.getStatus()).isEqualTo(WorkOrderStatus.APPROVED);
        assertThat(w.getQuotedAmount()).isEqualByComparingTo("15000");
        assertThat(w.getApprovedBy()).isNull();
    }

    @Test
    void approvingAgainClearsTheWaitAndKeepsTheStatus() {
        WorkOrder w = approvedOrder("10000");
        w.start();
        w.reviseApprovedQuotation(new BigDecimal("15000"), null, null, null, null);
        assertThat(w.getStatus()).isEqualTo(WorkOrderStatus.IN_PROGRESS);
        assertThat(w.isAwaitingReapproval()).isTrue();
        UUID boss = UUID.randomUUID();
        w.approve(boss, "ok");
        assertThat(w.isAwaitingReapproval()).isFalse();
        assertThat(w.getStatus()).isEqualTo(WorkOrderStatus.IN_PROGRESS);
        assertThat(w.getApprovedBy()).isEqualTo(boss);
    }

    @Test
    void workCannotCompleteOrStartWhileTheRevisedQuoteIsUnapproved() {
        WorkOrder w = approvedOrder("10000");
        w.reviseApprovedQuotation(new BigDecimal("15000"), null, null, null, null);
        assertThatThrownBy(w::start).isInstanceOf(IllegalStateException.class).hasMessageContaining("approved");
        WorkOrder running = approvedOrder("10000");
        running.start();
        running.reviseApprovedQuotation(new BigDecimal("15000"), null, null, null, null);
        assertThatThrownBy(() -> running.complete(null, null, null, null, java.time.Instant.now()))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("approved");
    }

    @Test
    void anOrderThatWasNeverApprovedCannotUseTheRevisePath() {
        WorkOrder w = WorkOrder.create(TenantId.of(UUID.randomUUID()), "WO-2026-0002", UUID.randomUUID(), null, null,
                WorkOrderType.REPAIR, "x", null, WorkOrderPriority.NORMAL, null, null, null, null, null, UUID.randomUUID());
        assertThatThrownBy(() -> w.reviseApprovedQuotation(TEN, null, null, null, null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aNormalApprovalStillNeedsAQuotedOrder() {
        WorkOrder w = approvedOrder("10000");
        assertThatThrownBy(() -> w.approve(UUID.randomUUID(), null)).isInstanceOf(IllegalStateException.class);
    }
}
