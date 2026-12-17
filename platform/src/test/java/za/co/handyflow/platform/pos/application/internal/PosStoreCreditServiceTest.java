package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.pos.domain.model.PosCard;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.repository.PosCardRepository;
import za.co.handyflow.platform.pos.domain.repository.PosTransactionRepository;
import za.co.handyflow.platform.pos.dto.PosCardDtos.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Store credit for a STORE_CREDIT refund (G5): once per refund, for the refund's total, for its customer. */
class PosStoreCreditServiceTest {

    private final PosTransactionRepository transactions = mock(PosTransactionRepository.class);
    private final PosCardRepository cards = mock(PosCardRepository.class);
    private final PosCardService cardService = mock(PosCardService.class);
    private final AuditTrailFacade trail = mock(AuditTrailFacade.class);
    private final PosStoreCreditService service = new PosStoreCreditService(transactions, cards, cardService, trail);
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID(), refundId = UUID.randomUUID(), customer = UUID.randomUUID(), cardId = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private PosTransaction refund(UUID original, boolean completed, String method, UUID cust, String total) {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getOriginalTransactionId()).thenReturn(original); when(t.isCompleted()).thenReturn(completed); when(t.getPaymentMethod()).thenReturn(method);
        when(t.getCustomerId()).thenReturn(cust); when(t.getTotalAmount()).thenReturn(d(total)); when(t.getTransactionNumber()).thenReturn("REF-000007");
        when(transactions.findByIdAndTenantId(refundId, tenant)).thenReturn(Optional.of(t));
        return t;
    }

    private CardView view() { return new CardView(cardId, "STORE_CREDIT", "GC-••••-••••-4T8B", "ACTIVE", d("80"), d("80"), null, customer, null, null, true, null); }

    @Test void aStoreCreditRefundBecomesACardForTheCustomerForExactlyTheRefundTotal() {
        refund(UUID.randomUUID(), true, "STORE_CREDIT", customer, "80.00");
        when(cardService.issue(eq(tenant), eq("STORE_CREDIT"), eq(d("80.00")), eq(customer), eq(null), eq(refundId), eq(user), any()))
                .thenReturn(new Issued(view(), "GC-7K2M-Q9XD-4T8B"));
        when(cardService.activate(eq(tenant), eq(cardId), eq(user), any())).thenReturn(view());
        StoreCredit out = service.issueForRefund(tenant, refundId, user, "A");
        assertThat(out.code()).isEqualTo("GC-7K2M-Q9XD-4T8B");
        assertThat(out.repeat()).isFalse();
        verify(trail).record(eq(tenant), eq("POS_STORE_CREDIT_ISSUED"), eq("POS_CARD"), eq(cardId), any(), any());
    }

    @Test void askingAgainFindsTheCardWithoutTheCodeAndMakesNothingNew() {
        refund(UUID.randomUUID(), true, "STORE_CREDIT", customer, "80.00");
        PosCard first = mock(PosCard.class);
        when(first.getId()).thenReturn(cardId); when(first.getStatus()).thenReturn("ACTIVE"); when(first.getBalance()).thenReturn(d("80"));
        when(first.getFaceValue()).thenReturn(d("80")); when(first.getKind()).thenReturn("STORE_CREDIT"); when(first.getLastFour()).thenReturn("4T8B");
        when(cards.findBySourceRefund(tenant, refundId)).thenReturn(Optional.of(first));
        StoreCredit out = service.issueForRefund(tenant, refundId, user, "A");
        assertThat(out.repeat()).isTrue();
        assertThat(out.code()).isNull();
        verify(cardService, never()).issue(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void nothingIsIssuedForASaleACashRefundNoCustomerOrAnUnknownRefund() {
        refund(null, true, "STORE_CREDIT", customer, "80");
        assertThatThrownBy(() -> service.issueForRefund(tenant, refundId, user, "A")).isInstanceOf(BusinessException.class).hasMessageContaining("only be issued for a refund");
        refund(UUID.randomUUID(), true, "CASH", customer, "80");
        assertThatThrownBy(() -> service.issueForRefund(tenant, refundId, user, "A")).hasMessageContaining("not given as store credit");
        refund(UUID.randomUUID(), true, "STORE_CREDIT", null, "80");
        assertThatThrownBy(() -> service.issueForRefund(tenant, refundId, user, "A")).hasMessageContaining("customer");
        when(transactions.findByIdAndTenantId(refundId, tenant)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.issueForRefund(tenant, refundId, user, "A")).isInstanceOf(NotFoundException.class);
        verify(cardService, never()).issue(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void aRefundThatWasPartOfAnExchangeIsRefusedSoTheCustomerIsNotPaidTwice() {
        PosTransaction t = refund(UUID.randomUUID(), true, "STORE_CREDIT", customer, "80.00");
        when(t.getExchangeId()).thenReturn(UUID.randomUUID());
        assertThatThrownBy(() -> service.issueForRefund(tenant, refundId, user, "A"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("exchange");
        verify(cardService, never()).issue(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void waitingListsRefundsWithNoCodeAndNoCardDetails() {
        PosTransaction t = mock(PosTransaction.class);
        when(t.getId()).thenReturn(refundId); when(t.getTransactionNumber()).thenReturn("REF-000007"); when(t.getTotalAmount()).thenReturn(d("80.00"));
        when(t.getCustomerName()).thenReturn("Thandi");
        when(transactions.findStoreCreditsWaiting(eq(tenant), any(Pageable.class))).thenReturn(List.of(t));
        List<CreditWaiting> out = service.waiting(tenant);
        assertThat(out).hasSize(1);
        assertThat(out.get(0).refundId()).isEqualTo(refundId);
        assertThat(out.get(0).amount()).isEqualByComparingTo("80.00");
    }
}
