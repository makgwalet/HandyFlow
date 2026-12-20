package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.ProcessRefundRequest;
import za.co.handyflow.platform.pos.dto.TransactionResponse;
import za.co.handyflow.platform.pos.dto.VoidTransactionRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** G5b: a refund of a gift-card sale can be given as store credit instead of going back onto the card. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosCardRefundStoreCreditTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @Mock PosCardRedeemer cardRedeemer;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID(), customer = UUID.randomUUID();
    private final List<PosTransaction> txns = new ArrayList<>();
    private final List<PosTransactionItem> lines = new ArrayList<>();

    @BeforeEach
    void memory() {
        ReflectionTestUtils.setField(service, "cardRedeemer", cardRedeemer);
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(transactionRepo.save(any())).thenAnswer(i -> { PosTransaction t = i.getArgument(0); if (!txns.contains(t)) txns.add(t); return t; });
        when(transactionItemRepo.save(any())).thenAnswer(i -> { PosTransactionItem l = i.getArgument(0); if (!lines.contains(l)) lines.add(l); return l; });
        when(transactionRepo.findByIdAndTenantId(any(), any())).thenAnswer(i -> txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionRepo.findByIdAndTenantIdForUpdate(any(), any())).thenAnswer(i -> txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionItemRepo.findByTransactionId(any())).thenAnswer(i -> lines.stream().filter(l -> l.getTransactionId().equals(i.<UUID>getArgument(0))).toList());
        when(transactionRepo.findByOriginalTransactionIdAndTenantId(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> i.<UUID>getArgument(0).equals(t.getOriginalTransactionId())).toList());
    }

    private PosTransaction cardSale(UUID customerId) {
        PosTransaction sale = PosTransaction.create(tenant, "POS-000001", customerId, customerId == null ? null : "Cy", "VOUCHER", null, null, null, null, user, "Ann", null);
        sale.setTotals(new BigDecimal("200.00"), new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("230.00"));
        txns.add(sale);
        lines.add(PosTransactionItem.create(sale.getId(), tenant.getValue(), null, "Widget", null, new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));
        when(cardRedeemer.paidByCard(tenant, sale.getId())).thenReturn(true);
        return sale;
    }

    private TransactionResponse refund(PosTransaction sale, String method) {
        PosTransactionItem line = lines.stream().filter(l -> l.getTransactionId().equals(sale.getId())).findFirst().orElseThrow();
        return service.processRefund(tenant, sale.getId(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line.getId(), new BigDecimal("1"))), method, "Faulty", null));
    }

    @Test void askingForStoreCreditLeavesTheCardAloneAndRecordsTheMethod() {
        PosTransaction sale = cardSale(customer);
        TransactionResponse r = refund(sale, "STORE_CREDIT");
        assertThat(r.paymentMethod()).isEqualTo("STORE_CREDIT");
        assertThat(r.totalAmount()).isEqualByComparingTo("115.00");
        verify(cardRedeemer, never()).checkRefundFitsCards(any(), any(), any());
        verify(cardRedeemer, never()).returnForRefund(any(), any(), any(), any(), any(), anyString());
    }

    @Test void withoutAskingTheRefundStillGoesBackToTheCardAsBefore() {
        PosTransaction sale = cardSale(customer);
        TransactionResponse r = refund(sale, null);
        assertThat(r.paymentMethod()).isEqualTo("VOUCHER");
        verify(cardRedeemer).checkRefundFitsCards(any(), any(), any());
        verify(cardRedeemer).returnForRefund(any(), any(), any(), any(), any(), anyString());
    }

    @Test void storeCreditNeedsACustomerOnTheSaleAndNothingIsWritten() {
        PosTransaction sale = cardSale(null);
        assertThatThrownBy(() -> refund(sale, "STORE_CREDIT")).isInstanceOf(BusinessException.class).hasMessageContaining("belongs to a customer");
        assertThat(txns).hasSize(1);
    }

    @Test void aCardSalePartlyRefundedAsStoreCreditCannotBeVoidedSoTheMoneyIsNotPaidTwice() {
        PosTransaction sale = cardSale(customer);
        refund(sale, "STORE_CREDIT");
        assertThatThrownBy(() -> service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Oops"), user))
                .isInstanceOf(BusinessException.class).hasMessageContaining("store credit");
        verify(cardRedeemer, never()).returnForVoid(any(), any(), any());
    }

    @Test void aCardSaleRefundedOnlyBackToTheCardCanStillBeVoided() {
        PosTransaction sale = cardSale(customer);
        refund(sale, null);
        service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Wrong customer"), user);
        verify(cardRedeemer).returnForVoid(tenant, sale.getId(), user);
    }
}
