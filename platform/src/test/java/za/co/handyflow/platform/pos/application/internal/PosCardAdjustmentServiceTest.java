package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosCardAdjustment;
import za.co.handyflow.platform.pos.domain.repository.PosCardAdjustmentRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardEntryRepository;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PosCardAdjustmentServiceTest {

    private final PosCardAdjustmentRepository adjustments = mock(PosCardAdjustmentRepository.class);
    private final PosCardRepository cards = mock(PosCardRepository.class);
    private final PosCardEntryRepository entries = mock(PosCardEntryRepository.class);
    private final PosCardService cardService = mock(PosCardService.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final PosCardAdjustmentService service = new PosCardAdjustmentService(adjustments, cards, entries, cardService, trail);

    private final TenantId tenant = TenantId.generate();
    private final UUID asker = UUID.randomUUID(), approver = UUID.randomUUID(), cardId = UUID.randomUUID(), adjId = UUID.randomUUID();

    private PosCard card(String balance, String status) {
        PosCard c = mock(PosCard.class);
        when(c.getId()).thenReturn(cardId); when(c.getBalance()).thenReturn(new BigDecimal(balance)); when(c.getStatus()).thenReturn(status);
        when(c.getLastFour()).thenReturn("4821");
        when(cardService.lock(tenant, cardId)).thenReturn(c);
        when(cards.findOne(tenant, cardId)).thenReturn(Optional.of(c));
        when(cardService.requireOn(tenant)).thenReturn(new Settings(true, 5, 15, new BigDecimal("500"), null, null));
        return c;
    }

    private PosCardAdjustment pending(String change) {
        PosCardAdjustment a = PosCardAdjustment.request(tenant, cardId, new BigDecimal(change), "Till error", asker, "Ann");
        when(adjustments.lockOne(eq(tenant), any())).thenReturn(Optional.of(a));
        return a;
    }

    @Test void askingChangesNothingButSavesARequest() {
        card("100.00", "ACTIVE");
        when(adjustments.save(any())).thenAnswer(i -> i.getArgument(0));
        AdjustmentView v = service.request(tenant, cardId, new AdjustRequest(new BigDecimal("20"), " Till error "), asker, "Ann");
        assertThat(v.status()).isEqualTo("PENDING");
        assertThat(v.reason()).isEqualTo("Till error");
        assertThat(v.maskedCode()).endsWith("4821");
        verify(cards, never()).moveBalance(any(), any(), any(), any());
        verify(entries, never()).save(any());
    }

    @Test void aBadRequestIsRefusedAndNothingIsSaved() {
        card("100.00", "ACTIVE");
        assertThatThrownBy(() -> service.request(tenant, cardId, new AdjustRequest(new BigDecimal("-101"), "x"), asker, "Ann")).hasMessageContaining("below zero");
        card("100.00", "CANCELLED");
        assertThatThrownBy(() -> service.request(tenant, cardId, new AdjustRequest(new BigDecimal("5"), "x"), asker, "Ann")).hasMessageContaining("active");
        verify(adjustments, never()).save(any());
    }

    @Test void anotherPersonApprovingMovesTheBalanceAndWritesOneEntryWithBothPeople() {
        card("100.00", "ACTIVE"); PosCardAdjustment a = pending("20.00");
        when(cards.moveBalance(tenant, cardId, new BigDecimal("100.00"), new BigDecimal("120.00"))).thenReturn(1);
        AdjustmentView v = service.approve(tenant, adjId, "ok", approver, "Bob");
        assertThat(v.status()).isEqualTo("APPROVED");
        assertThat(a.getDecidedBy()).isEqualTo(approver);
        verify(entries).save(argThat(e -> "ADJUST".equals(e.getEntryType()) && e.getAmount().compareTo(new BigDecimal("20.00")) == 0
                && asker.equals(e.getCreatedBy()) && approver.equals(e.getApprovedBy()) && e.getIdempotencyKey().startsWith("ADJUST:")));
    }

    @Test void theSamePersonCannotApproveTheirOwnRequestAndNothingMoves() {
        card("100.00", "ACTIVE"); pending("20.00");
        assertThatThrownBy(() -> service.approve(tenant, adjId, null, asker, "Ann")).hasMessageContaining("Someone else");
        verify(cards, never()).moveBalance(any(), any(), any(), any());
        verify(entries, never()).save(any());
    }

    @Test void aDecidedRequestCannotBeApprovedAgain() {
        card("100.00", "ACTIVE"); PosCardAdjustment a = pending("20.00");
        a.decide("REJECTED", approver, "Bob", "no");
        assertThatThrownBy(() -> service.approve(tenant, adjId, null, UUID.randomUUID(), "Cy")).hasMessageContaining("already been decided");
        verify(entries, never()).save(any());
    }

    @Test void aBalanceThatFellInTheMeantimeStopsAReductionAtApproval() {
        card("10.00", "ACTIVE"); pending("-20.00");
        assertThatThrownBy(() -> service.approve(tenant, adjId, null, approver, "Bob")).hasMessageContaining("below zero");
        verify(entries, never()).save(any());
    }

    @Test void aCardThatIsNoLongerActiveStopsApproval() {
        card("0.00", "CANCELLED"); pending("20.00");
        assertThatThrownBy(() -> service.approve(tenant, adjId, null, approver, "Bob")).hasMessageContaining("active");
        verify(entries, never()).save(any());
    }

    @Test void aBalanceMovedByAnotherChangeUnderUsIsReportedNotHidden() {
        card("100.00", "ACTIVE"); pending("20.00");
        when(cards.moveBalance(any(), any(), any(), any())).thenReturn(0);
        assertThatThrownBy(() -> service.approve(tenant, adjId, null, approver, "Bob")).hasMessageContaining("changed");
    }

    @Test void refusingNeedsAReasonAndAnotherPersonAndMovesNothing() {
        card("100.00", "ACTIVE"); PosCardAdjustment a = pending("20.00");
        assertThatThrownBy(() -> service.reject(tenant, adjId, " ", approver, "Bob")).hasMessageContaining("why");
        assertThatThrownBy(() -> service.reject(tenant, adjId, "no", asker, "Ann")).hasMessageContaining("Someone else");
        assertThat(service.reject(tenant, adjId, "Not allowed", approver, "Bob").status()).isEqualTo("REJECTED");
        assertThat(a.getDecisionNote()).isEqualTo("Not allowed");
        verify(cards, never()).moveBalance(any(), any(), any(), any());
        verify(entries, never()).save(any());
    }

    @Test void theListDefaultsToPendingAndRefusesAnUnknownStatus() {
        when(adjustments.findByStatus(eq(tenant), eq("PENDING"), any())).thenReturn(List.of());
        assertThat(service.list(tenant, null)).isEmpty();
        assertThatThrownBy(() -> service.list(tenant, "DONE")).hasMessageContaining("PENDING, APPROVED or REJECTED");
    }
}
