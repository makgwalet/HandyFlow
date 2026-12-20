package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosPayment;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Payment records through the sale, refund and void paths (phase 1B-3b). In-memory lists stand in for the repositories. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosPaymentRecordingTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosPaymentRepository paymentRepo;
    @Mock VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final List<PosTransaction> txns = new ArrayList<>();
    private final List<PosTransactionItem> lines = new ArrayList<>();
    private final List<PosPayment> payments = new ArrayList<>();

    @BeforeEach void memory() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.recordPayments(tenant)).thenReturn(true);
        when(transactionRepo.save(any())).thenAnswer(i -> { PosTransaction t = i.getArgument(0); if (!txns.contains(t)) txns.add(t); return t; });
        when(transactionItemRepo.save(any())).thenAnswer(i -> { PosTransactionItem l = i.getArgument(0); if (!lines.contains(l)) lines.add(l); return l; });
        when(transactionRepo.findByIdAndTenantId(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionRepo.findByIdAndTenantIdForUpdate(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionItemRepo.findByTransactionId(any())).thenAnswer(i ->
                lines.stream().filter(l -> l.getTransactionId().equals(i.<UUID>getArgument(0))).toList());
        when(transactionRepo.findByOriginalTransactionIdAndTenantId(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> i.<UUID>getArgument(0).equals(t.getOriginalTransactionId())).toList());
        when(paymentRepo.save(any())).thenAnswer(i -> { PosPayment p = i.getArgument(0); if (!payments.contains(p)) payments.add(p); return p; });
        when(paymentRepo.findByTransaction(any(), any())).thenAnswer(i ->
                payments.stream().filter(p -> p.getTransactionId().equals(i.<UUID>getArgument(1))).toList());
        when(paymentRepo.sumRefunded(any(), any())).thenAnswer(i ->
                payments.stream().filter(p -> "REFUND".equals(p.getDirection()) && i.<UUID>getArgument(1).equals(p.getOriginalPaymentId()))
                        .map(PosPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static ProcessSaleRequest sale(String method, BigDecimal tendered, String ref, List<SplitPaymentLine> split) {
        return new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Item", new BigDecimal("2"), new BigDecimal("100.00"), null)),
                method, tendered, ref, split, null, null, null);
    }

    @Test void aCardSaleWritesOneConfirmedRowForTheWholeTotal() {
        TransactionResponse r = service.processSale(tenant, user, "Ann", sale("CARD", null, "AUTH-1", null));
        assertThat(payments).singleElement().satisfies(p -> {
            assertThat(p.getDirection()).isEqualTo("SALE");
            assertThat(p.getMethod()).isEqualTo("CARD");
            assertThat(p.getAmount()).isEqualByComparingTo(r.totalAmount());
            assertThat(p.getProviderRef()).isEqualTo("AUTH-1");
            assertThat(p.getStatus()).isEqualTo("CONFIRMED");
            assertThat(p.getTransactionId()).isEqualTo(r.id());
        });
    }

    @Test void aSplitSaleWritesOneRowPerLeg() {
        var split = List.of(new SplitPaymentLine("CASH", new BigDecimal("100.00"), new BigDecimal("100.00"), null),
                new SplitPaymentLine("CARD", new BigDecimal("130.00"), null, "AUTH-2"));
        service.processSale(tenant, user, "Ann", sale("SPLIT", null, null, split));
        assertThat(payments).extracting(PosPayment::getMethod).containsExactly("CASH", "CARD");
    }

    @Test void withTheSettingOffNothingIsWritten() {
        when(posSettingsService.recordPayments(tenant)).thenReturn(false);
        service.processSale(tenant, user, "Ann", sale("CARD", null, "AUTH-1", null));
        verify(paymentRepo, never()).save(any());
    }

    @Test void aLegThatCannotBeStoredIsLeftOutAndNotedNeverRefused() {
        var split = List.of(new SplitPaymentLine("CASH", new BigDecimal("230.00"), new BigDecimal("230.00"), null),
                new SplitPaymentLine("BITCOIN", BigDecimal.ZERO, null, null));
        service.processSale(tenant, user, "Ann", sale("SPLIT", null, null, split));
        assertThat(payments).singleElement().extracting(PosPayment::getMethod).isEqualTo("CASH");
        verify(trail).record(eq(tenant), eq("POS_PAYMENT_NOTE"), any(), any(), any(), any());
    }

    @Test void aReusedReferenceIsNotedAndTheSaleStillGoesThrough() {
        when(paymentRepo.saleRefUsed(tenant, "CARD", "AUTH-1")).thenReturn(true);
        service.processSale(tenant, user, "Ann", sale("CARD", null, "AUTH-1", null));
        assertThat(payments).hasSize(1);
        verify(trail).record(eq(tenant), eq("POS_PAYMENT_NOTE"), any(), any(), any(), any());
    }

    private PosTransaction paidSale(String method) {
        PosTransaction sale = PosTransaction.create(tenant, "POS-000001", null, null, method, null, null, null, null, user, "Ann", null);
        sale.setTotals(new BigDecimal("200.00"), new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("230.00"));
        txns.add(sale);
        lines.add(PosTransactionItem.create(sale.getId(), tenant.getValue(), null, "Widget", null,
                new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));
        payments.add(PosPayment.forSale(tenant, sale.getId(), method, new BigDecimal("230.00"), null, "AUTH-1", null, null, user));
        return sale;
    }

    private TransactionResponse refund(PosTransaction sale, String method, boolean manager) {
        PosTransactionItem line = lines.stream().filter(l -> l.getTransactionId().equals(sale.getId())).findFirst().orElseThrow();
        return service.processRefund(tenant, sale.getId(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line.getId(), BigDecimal.ONE)), method, "Faulty", null), manager);
    }

    @Test void aRefundWritesARowLinkedToTheOriginalPaymentByTheSameMethod() {
        PosTransaction sale = paidSale("CARD");
        TransactionResponse r = refund(sale, null, false);
        PosPayment original = payments.get(0);
        assertThat(payments).hasSize(2);
        PosPayment back = payments.get(1);
        assertThat(back.getDirection()).isEqualTo("REFUND");
        assertThat(back.getMethod()).isEqualTo("CARD");
        assertThat(back.getOriginalPaymentId()).isEqualTo(original.getId());
        assertThat(back.getAmount()).isEqualByComparingTo(r.totalAmount());
    }

    @Test void refundsNeverTakeBackMoreThanThePaymentHolds() {
        PosTransaction sale = paidSale("CARD");
        refund(sale, null, false);
        refund(sale, null, false);
        BigDecimal paidBack = payments.stream().filter(p -> "REFUND".equals(p.getDirection()))
                .map(PosPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(paidBack).isEqualByComparingTo("230.00");
    }

    @Test void aRefundByAnotherMethodNeedsAManager() {
        PosTransaction sale = paidSale("CARD");
        assertThatThrownBy(() -> refund(sale, "CASH", false)).isInstanceOf(BusinessException.class).hasMessageContaining("paid by CASH");
        assertThat(payments).hasSize(1);
        refund(sale, "CASH", true);
        assertThat(payments.get(1).getMethod()).isEqualTo("CASH");
        assertThat(payments.get(1).getOriginalPaymentId()).isNull();
    }

    @Test void aSaleWithoutRecordsIsRefundedAsBefore() {
        PosTransaction sale = paidSale("CARD");
        payments.clear();
        refund(sale, "CASH", false);
        assertThat(payments).singleElement().satisfies(p -> {
            assertThat(p.getMethod()).isEqualTo("CASH");
            assertThat(p.getOriginalPaymentId()).isNull();
        });
    }

    @Test void voidingASaleReversesItsPayments() {
        PosTransaction sale = paidSale("CARD");
        service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Wrong item"), user);
        assertThat(payments).singleElement().extracting(PosPayment::getStatus).isEqualTo("REVERSED");
    }

    @Test void paymentsOfAnotherTenantsTransactionAreNotFound() {
        assertThatThrownBy(() -> service.getPayments(tenant, UUID.randomUUID())).isInstanceOf(NotFoundException.class);
    }

    @Test void paymentsAreListedWithTheChangeForCash() {
        PosTransaction sale = paidSale("CARD");
        payments.add(PosPayment.forSale(tenant, sale.getId(), "CASH", new BigDecimal("50.00"), new BigDecimal("60.00"), null, null, null, user));
        assertThat(service.getPayments(tenant, sale.getId())).extracting(PaymentResponse::change)
                .usingComparatorForType(BigDecimal::compareTo, BigDecimal.class)
                .containsExactly(BigDecimal.ZERO, new BigDecimal("10.00"));
    }
}
