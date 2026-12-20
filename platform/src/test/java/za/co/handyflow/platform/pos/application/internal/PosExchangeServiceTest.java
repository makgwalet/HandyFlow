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
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Linked exchanges (phase 2D) through the service, with in-memory lists for the repositories.
 * A unit test cannot show the database rollback of a refused exchange; the refusal messages are checked here and the
 * all-or-nothing behaviour is the surrounding transaction's.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosExchangeServiceTest {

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
    private int seq = 0;

    @BeforeEach void memory() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(posSettingsService.exchanges(tenant)).thenReturn(true);
        when(posSettingsService.recordPayments(tenant)).thenReturn(true);
        when(numberAllocator.next(any(), any())).thenAnswer(i -> ++seq);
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
        when(paymentRepo.sumRefunded(any(), any())).thenReturn(BigDecimal.ZERO);
    }

    /** An earlier card sale of 2 x R100 (R230 with VAT). */
    private TransactionResponse original(String method) {
        return service.processSale(tenant, user, "Ann", new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Widget", new BigDecimal("2"), new BigDecimal("100.00"), null)),
                method, null, "AUTH-1", null, null, null, null));
    }

    private ExchangeRequest exchange(TransactionResponse orig, String newPrice, String method, String tendered) {
        UUID line = lines.stream().filter(l -> l.getTransactionId().equals(orig.id())).findFirst().orElseThrow().getId();
        return new ExchangeRequest(
                List.of(new ProcessRefundRequest.RefundLine(line, new BigDecimal("1"), null)), "Wrong size", null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Bigger widget", BigDecimal.ONE, new BigDecimal(newPrice), null)),
                method, tendered == null ? null : new BigDecimal(tendered), "AUTH-2", null);
    }

    @Test void anEvenExchangeMovesNoMoneyAndLinksTheTwoRows() {
        TransactionResponse orig = original("CARD");
        ExchangeResponse r = service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "100.00", null, null), true, null);

        assertThat(r.customerPays()).isEqualByComparingTo("0");
        assertThat(r.returnedTotal()).isEqualByComparingTo("115.00");
        assertThat(r.newTotal()).isEqualByComparingTo("115.00");
        assertThat(r.refund().paymentMethod()).isEqualTo("STORE_CREDIT");
        PosTransaction refund = txns.stream().filter(t -> t.getId().equals(r.refund().id())).findFirst().orElseThrow();
        PosTransaction sale = txns.stream().filter(t -> t.getId().equals(r.sale().id())).findFirst().orElseThrow();
        assertThat(refund.getExchangeId()).isNotNull().isEqualTo(sale.getExchangeId()).isEqualTo(r.exchangeId());
        assertThat(payments.stream().filter(p -> p.getTransactionId().equals(sale.getId())))
                .singleElement().satisfies(p -> { assertThat(p.getMethod()).isEqualTo("VOUCHER"); assertThat(p.getAmount()).isEqualByComparingTo("115.00"); });
    }

    @Test void aDearerExchangeTakesOnlyTheDifferenceByTheChosenMethod() {
        TransactionResponse orig = original("CARD");
        ExchangeResponse r = service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "200.00", "CARD", null), true, null);

        assertThat(r.customerPays()).isEqualByComparingTo("115.00");
        assertThat(r.newTotal()).isEqualByComparingTo("230.00");
        assertThat(payments.stream().filter(p -> p.getTransactionId().equals(r.sale().id())))
                .extracting(PosPayment::getMethod, p -> p.getAmount().setScale(2))
                .containsExactly(org.assertj.core.groups.Tuple.tuple("VOUCHER", new BigDecimal("115.00")),
                                 org.assertj.core.groups.Tuple.tuple("CARD", new BigDecimal("115.00")));
    }

    @Test void cashHandedOverMustCoverTheDifference() {
        TransactionResponse orig = original("CARD");
        assertThatThrownBy(() -> service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "200.00", "CASH", "50.00"), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Cash handed over");
    }

    @Test void aCheaperExchangeIsRefused() {
        TransactionResponse orig = original("CARD");
        assertThatThrownBy(() -> service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "50.00", null, null), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("less than the returned items");
    }

    @Test void theDifferenceNeedsAMethodWhenThereIsOne() {
        TransactionResponse orig = original("CARD");
        assertThatThrownBy(() -> service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "200.00", null, null), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("Choose how the customer pays");
    }

    @Test void withTheSettingOffNothingIsWritten() {
        TransactionResponse orig = original("CARD");
        when(posSettingsService.exchanges(tenant)).thenReturn(false);
        int before = txns.size();
        assertThatThrownBy(() -> service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "100.00", null, null), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("not turned on");
        assertThat(txns).hasSize(before);
    }

    @Test void aSaleOnAccountOrARefundCannotBeExchanged() {
        PosTransaction acc = PosTransaction.create(tenant, "POS-ACC", null, null, "ACCOUNT", null, null, null, null, user, "Ann", null);
        acc.setTotals(new BigDecimal("200.00"), new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("230.00"));
        txns.add(acc);
        lines.add(PosTransactionItem.create(acc.getId(), tenant.getValue(), null, "Widget", null,
                new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));
        TransactionResponse onAccount = service.getTransaction(tenant, acc.getId());
        assertThatThrownBy(() -> service.processExchange(tenant, onAccount.id(), user, "Ann", exchange(onAccount, "100.00", null, null), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("on account");

        TransactionResponse orig = original("CARD");
        ExchangeResponse done = service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "100.00", null, null), true, null);
        assertThatThrownBy(() -> service.processExchange(tenant, done.refund().id(), user, "Ann", exchange(orig, "100.00", null, null), true, null))
                .isInstanceOf(BusinessException.class).hasMessageContaining("not a refund");
    }

    @Test void aCashierWithoutManagerRightsCanExchangeASaleThatWasPaidByCard() {
        TransactionResponse orig = original("CARD");
        ExchangeResponse r = service.processExchange(tenant, orig.id(), user, "Ann", exchange(orig, "100.00", null, null), false, null);
        assertThat(r.refund().paymentMethod()).isEqualTo("STORE_CREDIT");   // the "refund the way it was paid" check is skipped on purpose
    }

    @Test void aPlainRefundByStoreCreditStillNeedsAManager() {
        TransactionResponse orig = original("CARD");
        UUID line = lines.stream().filter(l -> l.getTransactionId().equals(orig.id())).findFirst().orElseThrow().getId();
        assertThatThrownBy(() -> service.processRefund(tenant, orig.id(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line, BigDecimal.ONE)), "STORE_CREDIT", "x", null), false))
                .isInstanceOf(BusinessException.class).hasMessageContaining("ask a manager");
    }
}
