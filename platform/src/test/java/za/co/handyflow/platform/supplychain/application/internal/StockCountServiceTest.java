package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;
import za.co.handyflow.platform.supplychain.domain.model.ScInventory;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCount;
import za.co.handyflow.platform.supplychain.domain.model.ScStockCountLine;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;
import za.co.handyflow.platform.supplychain.domain.repository.*;
import za.co.handyflow.platform.supplychain.dto.StockCountDtos.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StockCountServiceTest {

    @Mock ScStockCountRepository counts;
    @Mock ScStockCountLineRepository lines;
    @Mock ScCountPolicyRepository policies;
    @Mock ScInventoryRepository inventory;
    @Mock ScStockLocationRepository locations;
    @Mock ScStockMovementRepository movements;
    @Mock TenantSequenceService sequences;
    @Mock AuditTrailFacade trail;
    @InjectMocks StockCountService service;

    private final UUID tid = UUID.randomUUID();
    private final TenantId tenant = TenantId.of(tid);
    private final UUID counter = UUID.randomUUID(), manager = UUID.randomUUID();
    private ScStockCount count;
    private ScInventory inv;

    private ScStockCountLine line(String expected, String cost, String counted, String reason) {
        var l = ScStockCountLine.open(tid, count.getId(), inv.getId(), inv.getCatalogueItemId(), new BigDecimal(expected), new BigDecimal(cost));
        if (counted != null) {
            BigDecimal v = new BigDecimal(counted).subtract(new BigDecimal(expected));
            l.record(new BigDecimal(counted), v, StockCountRules.amount(v, new BigDecimal(cost)), v.signum() == 0 ? null : reason, StockCountRules.COUNTED, "", counter);
        }
        when(lines.findForCount(count.getId(), tid)).thenReturn(List.of(l));
        when(lines.lockByIdAndTenantId(l.getId(), tid)).thenReturn(Optional.of(l));
        return l;
    }

    @BeforeEach
    void setUp() {
        count = ScStockCount.open(tid, "CNT-000001", UUID.randomUUID(), false, null, counter, "Sam");
        inv = ScInventory.create(tid, count.getLocationId(), UUID.randomUUID());
        inv.adjustQty(new BigDecimal("10"), null);                       // 10 on hand
        when(counts.lockByIdAndTenantId(count.getId(), tid)).thenReturn(Optional.of(count));
        when(counts.findByIdAndTenantId(count.getId(), tid)).thenReturn(Optional.of(count));
        when(inventory.findByTenantIdAndId(tid, inv.getId())).thenReturn(Optional.of(inv));
        when(inventory.lockByTenantIdAndId(tid, inv.getId())).thenReturn(Optional.of(inv));
        when(policies.findById(tid)).thenReturn(Optional.empty());      // defaults: R500, 3 counts
        when(lines.earlierVariances(any(), any(), any(), any())).thenReturn(List.of());
    }

    @Test void aSmallVarianceIsAppliedAtSubmitAndTheCountCloses() {
        var l = line("10", "20.00", "8", "MISCOUNT");                    // -2 x 20 = -40
        service.submit(tenant, counter, "Sam", count.getId());
        assertThat(count.getStatus()).isEqualTo("CLOSED");
        assertThat(l.getStatus()).isEqualTo("AUTO_ACCEPTED");
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("8");
        var mv = ArgumentCaptor.forClass(ScStockMovement.class);
        verify(movements).save(mv.capture());
        assertThat(mv.getValue().getMovementType()).isEqualTo("ADJUSTMENT_DOWN");
        assertThat(mv.getValue().getReferenceType()).isEqualTo("STOCK_COUNT");
        assertThat(mv.getValue().getReferenceNumber()).isEqualTo("CNT-000001");
        assertThat(l.getMovementId()).isEqualTo(mv.getValue().getId());
    }

    @Test void aVarianceOfR500OrMoreWaitsAndChangesNoStock() {
        var l = line("10", "100.00", "5", "MISCOUNT");                   // -5 x 100 = -500
        service.submit(tenant, counter, "Sam", count.getId());
        assertThat(count.getStatus()).isEqualTo("SUBMITTED");
        assertThat(l.getStatus()).isEqualTo("NEEDS_REVIEW");
        assertThat(l.getReviewReasons()).isEqualTo("HIGH_VALUE");
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("10");
        verify(movements, never()).save(any());
    }

    @Test void aCountWithUncountedItemsCannotBeSubmitted() {
        line("10", "20.00", null, null);
        assertThatThrownBy(() -> service.submit(tenant, counter, "Sam", count.getId())).isInstanceOf(HandyFlowException.class).hasMessageContaining("not been counted");
        assertThat(count.getStatus()).isEqualTo("DRAFT");
    }

    @Test void theCounterCannotApproveTheirOwnCount() {
        var l = line("10", "100.00", "5", "MISCOUNT");
        service.submit(tenant, counter, "Sam", count.getId());
        assertThatThrownBy(() -> service.approve(tenant, counter, "Sam", l.getId(), null)).isInstanceOf(HandyFlowException.class).hasMessageContaining("someone else");
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("10");
    }

    @Test void aManagerApprovalAddsTheVarianceToWhatIsOnHandNowSoASaleIsKept() {
        var l = line("10", "100.00", "5", "MISCOUNT");                   // snapshot 10, counted 5: -5
        service.submit(tenant, counter, "Sam", count.getId());
        inv.adjustQty(new BigDecimal("-2"), null);                       // two sold while waiting: 8 on hand
        service.approve(tenant, manager, "Pat", l.getId(), "Checked");
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("3");        // 8 - 5, not 5
        assertThat(l.getStatus()).isEqualTo("APPROVED");
        assertThat(count.getStatus()).isEqualTo("CLOSED");
    }

    @Test void anApprovalThatStockHasOutrunIsRefusedAndNothingChanges() {
        var l = line("10", "100.00", "5", "MISCOUNT");
        service.submit(tenant, counter, "Sam", count.getId());
        inv.adjustQty(new BigDecimal("-8"), null);                       // only 2 left; a shortage of 5 no longer fits
        assertThatThrownBy(() -> service.approve(tenant, manager, "Pat", l.getId(), null)).isInstanceOf(HandyFlowException.class).hasMessageContaining("Count this item again");
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("2");
    }

    @Test void aRejectionNeedsANoteChangesNoStockAndLeavesTheItemOnTheInvestigationList() {
        var l = line("10", "100.00", "5", "MISCOUNT");
        service.submit(tenant, counter, "Sam", count.getId());
        assertThatThrownBy(() -> service.reject(tenant, manager, "Pat", l.getId(), " ")).isInstanceOf(HandyFlowException.class);
        service.reject(tenant, manager, "Pat", l.getId(), "Recount the back store");
        assertThat(l.getStatus()).isEqualTo("REJECTED_INVESTIGATE");
        assertThat(l.getMovementId()).isNull();
        assertThat(inv.getQtyOnHand()).isEqualByComparingTo("10");
        verify(movements, never()).save(any());
        assertThat(count.getStatus()).isEqualTo("CLOSED");               // a rejected line does not hold the count open
    }

    @Test void suspectedTheftNeedsAManagerEvenForOneCheapItem() {
        var l = line("10", "2.00", "9", "SUSPECTED_THEFT");
        service.submit(tenant, counter, "Sam", count.getId());
        assertThat(l.getStatus()).isEqualTo("NEEDS_REVIEW");
        assertThat(l.getReviewReasons()).isEqualTo("SUSPECTED_THEFT");
    }

    @Test void aControlledItemNeedsAManagerEvenForOneCheapItem() {
        inv.setControlled(true);
        var l = line("10", "2.00", "9", "MISCOUNT");
        service.submit(tenant, counter, "Sam", count.getId());
        assertThat(l.getStatus()).isEqualTo("NEEDS_REVIEW");
    }

    @Test void aRepeatedVarianceNeedsAManager() {
        when(lines.earlierVariances(any(), any(), any(), any())).thenReturn(List.of(true, true));
        var l = line("10", "2.00", "9", "MISCOUNT");
        service.submit(tenant, counter, "Sam", count.getId());
        assertThat(l.getReviewReasons()).isEqualTo("REPEATED_VARIANCE");
    }

    @Test void aBlindDraftHidesTheExpectedQuantityAndTheVerdictFromTheCounter() {
        var blind = ScStockCount.open(tid, "CNT-000002", count.getLocationId(), true, null, counter, "Sam");
        when(counts.findByIdAndTenantId(blind.getId(), tid)).thenReturn(Optional.of(blind));
        var l = ScStockCountLine.open(tid, blind.getId(), inv.getId(), inv.getCatalogueItemId(), new BigDecimal("10"), new BigDecimal("100.00"));
        l.record(new BigDecimal("5"), new BigDecimal("-5"), new BigDecimal("-500.00"), "MISCOUNT", "NEEDS_REVIEW", "HIGH_VALUE", counter);
        when(lines.findForCount(blind.getId(), tid)).thenReturn(List.of(l));
        var asCounter = service.get(tenant, blind.getId(), false);
        assertThat(asCounter.expectedHidden()).isTrue();
        assertThat(asCounter.lines().get(0).expectedQty()).isNull();
        assertThat(asCounter.lines().get(0).varianceQty()).isNull();
        assertThat(asCounter.lines().get(0).status()).isNull();
        assertThat(asCounter.lines().get(0).countedQty()).isEqualByComparingTo("5");
        var asReviewer = service.get(tenant, blind.getId(), true);
        assertThat(asReviewer.lines().get(0).expectedQty()).isEqualByComparingTo("10");
    }

    @Test void aCountOfAnEmptyLocationIsRefused() {
        var loc = UUID.randomUUID();
        when(locations.findActiveByTenantIdAndId(tid, loc)).thenReturn(Optional.of(org.mockito.Mockito.mock(za.co.handyflow.platform.supplychain.domain.model.ScStockLocation.class)));
        when(inventory.findByTenantIdAndLocation(tid, loc)).thenReturn(List.of());
        assertThatThrownBy(() -> service.create(tenant, counter, "Sam", new CreateCount(loc, false, null, null))).isInstanceOf(HandyFlowException.class);
    }

    @Test void theThresholdSettingIsRefusedBelowZero() {
        assertThatThrownBy(() -> service.updatePolicy(tenant, manager, "Pat", new UpdatePolicy(new BigDecimal("-1"), null))).isInstanceOf(HandyFlowException.class);
        verify(policies, never()).save(any());
    }

    @Test void aBlindCounterIsNeverToldAReasonIsNeededSoAMissingOneIsRecordedAsOther() {
        var blind = ScStockCount.open(tid, "CNT-000003", count.getLocationId(), true, null, counter, "Sam");
        when(counts.lockByIdAndTenantId(blind.getId(), tid)).thenReturn(Optional.of(blind));
        var l = ScStockCountLine.open(tid, blind.getId(), inv.getId(), inv.getCatalogueItemId(), new BigDecimal("10"), new BigDecimal("20.00"));
        when(lines.findForCount(blind.getId(), tid)).thenReturn(List.of(l));
        service.recordCounts(tenant, counter, blind.getId(), new RecordCounts(List.of(new CountEntry(l.getId(), new BigDecimal("8"), null))));
        assertThat(l.getReasonCode()).isEqualTo("OTHER");
    }

    @Test void aSightedCounterIsStillAskedForAReason() {
        var l = line("10", "20.00", null, null);
        assertThatThrownBy(() -> service.recordCounts(tenant, counter, count.getId(), new RecordCounts(List.of(new CountEntry(l.getId(), new BigDecimal("8"), null)))))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("reason");
    }
}
