package za.co.handyflow.platform.supplychain.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScStockCountTest {

    private static ScStockCount draft() {
        return ScStockCount.open(UUID.randomUUID(), "CNT-000001", UUID.randomUUID(), true, null, UUID.randomUUID(), "Sam");
    }

    private static ScStockCountLine waiting() {
        var l = ScStockCountLine.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10"), new BigDecimal("120.00"));
        l.record(new BigDecimal("4"), new BigDecimal("-6"), new BigDecimal("-720.00"), "MISCOUNT", "NEEDS_REVIEW", "HIGH_VALUE", UUID.randomUUID());
        return l;
    }

    @Test void aCountStartsAsADraftAndSubmitsToWaitingOrStraightToClosed() {
        var a = draft();
        assertThat(a.isDraft()).isTrue();
        a.submit("SUBMITTED", UUID.randomUUID());
        assertThat(a.getStatus()).isEqualTo("SUBMITTED");
        assertThat(a.getClosedAt()).isNull();
        var b = draft();
        b.submit("CLOSED", UUID.randomUUID());
        assertThat(b.getClosedAt()).isNotNull();
        assertThat(b.isFinal()).isTrue();
    }

    @Test void aCountCannotBeSubmittedTwiceOrToAnUnrelatedStatus() {
        var c = draft();
        assertThatThrownBy(() -> c.submit("DRAFT", UUID.randomUUID())).isInstanceOf(IllegalArgumentException.class);
        c.submit("SUBMITTED", UUID.randomUUID());
        assertThatThrownBy(() -> c.submit("CLOSED", UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test void onlyASubmittedCountClosesAfterReviewAndOnlyADraftIsCancelled() {
        var c = draft();
        assertThatThrownBy(c::closeAfterReview).isInstanceOf(IllegalStateException.class);
        c.submit("SUBMITTED", UUID.randomUUID());
        assertThatThrownBy(c::cancel).isInstanceOf(IllegalStateException.class);
        c.closeAfterReview();
        assertThat(c.getStatus()).isEqualTo("CLOSED");
        assertThatThrownBy(c::closeAfterReview).isInstanceOf(IllegalStateException.class);
    }

    @Test void aLineKeepsItsSnapshotAndIsApprovedOnce() {
        var l = waiting();
        assertThat(l.getExpectedQty()).isEqualByComparingTo("10");
        assertThat(l.getUnitCost()).isEqualByComparingTo("120.00");
        l.approve(UUID.randomUUID(), "Pat", null);
        assertThat(l.getStatus()).isEqualTo("APPROVED");
        UUID movement = UUID.randomUUID();
        l.applied(movement);
        assertThatThrownBy(() -> l.applied(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> l.approve(UUID.randomUUID(), "Pat", null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> l.record(BigDecimal.ONE, BigDecimal.ONE, null, null, "COUNTED", null, UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test void aRejectionNeedsANoteChangesNoStockAndIsNeverApplied() {
        var l = waiting();
        assertThatThrownBy(() -> l.reject(UUID.randomUUID(), "Pat", " ")).isInstanceOf(IllegalArgumentException.class);
        l.reject(UUID.randomUUID(), "Pat", "Recount the back store");
        assertThat(l.getStatus()).isEqualTo("REJECTED_INVESTIGATE");
        assertThat(l.getMovementId()).isNull();
        assertThatThrownBy(() -> l.applied(UUID.randomUUID())).isInstanceOf(IllegalStateException.class);
    }

    @Test void aLineThatIsNotWaitingCannotBeApprovedOrRejected() {
        var l = ScStockCountLine.open(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, null);
        assertThatThrownBy(() -> l.approve(UUID.randomUUID(), "Pat", null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> l.reject(UUID.randomUUID(), "Pat", "x")).isInstanceOf(IllegalStateException.class);
    }

    @Test void thePolicyRefusesANegativeThresholdAndZeroCounts() {
        var p = ScCountPolicy.create(UUID.randomUUID());
        assertThat(p.getVarianceThreshold()).isEqualByComparingTo("500.00");
        assertThat(p.getRepeatCounts()).isEqualTo(3);
        assertThatThrownBy(() -> p.update(new BigDecimal("-1"), null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> p.update(null, 0, null, null)).isInstanceOf(IllegalArgumentException.class);
        p.update(new BigDecimal("250"), 4, UUID.randomUUID(), "Sam");
        assertThat(p.getVarianceThreshold()).isEqualByComparingTo("250");
        assertThat(p.getRepeatCounts()).isEqualTo(4);
    }
}
