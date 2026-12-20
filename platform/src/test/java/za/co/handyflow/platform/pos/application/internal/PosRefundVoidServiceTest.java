package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosTransaction;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.pos.dto.ProcessRefundRequest;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.pos.dto.TransactionResponse;
import za.co.handyflow.platform.pos.dto.VoidTransactionRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Refund and void rules (phase 1A-6 and 1A-7) through the service, with repositories replaced by small in-memory lists
 * so a refund created by the service is visible to the checks that follow it.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosRefundVoidServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock PosNumberAllocator numberAllocator;
    @Mock za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final List<PosTransaction> txns = new ArrayList<>();
    private final List<PosTransactionItem> lines = new ArrayList<>();

    @BeforeEach
    void memory() {
        when(vatRateProvider.ratePercent()).thenReturn(new BigDecimal("15.00"));
        when(transactionRepo.save(any())).thenAnswer(i -> {
            PosTransaction t = i.getArgument(0);
            if (!txns.contains(t)) txns.add(t);
            return t;
        });
        when(transactionItemRepo.save(any())).thenAnswer(i -> {
            PosTransactionItem l = i.getArgument(0);
            if (!lines.contains(l)) lines.add(l);
            return l;
        });
        when(transactionRepo.findByIdAndTenantId(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionRepo.findByIdAndTenantIdForUpdate(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> t.getId().equals(i.<UUID>getArgument(0))).findFirst());
        when(transactionItemRepo.findByTransactionId(any())).thenAnswer(i ->
                lines.stream().filter(l -> l.getTransactionId().equals(i.<UUID>getArgument(0))).toList());
        when(transactionRepo.findByOriginalTransactionIdAndTenantId(any(), any())).thenAnswer(i ->
                txns.stream().filter(t -> i.<UUID>getArgument(0).equals(t.getOriginalTransactionId())).toList());
    }

    /** A sale of 2 x R100 (VAT 15%) with a 10% sale discount: lines total 230.00, paid 207.00, VAT 27.00. */
    private PosTransaction discountedSale(UUID catalogueId) {
        PosTransaction sale = PosTransaction.create(tenant, "POS-000001", null, null, "CARD", null, null, null, null, user, "Ann", null);
        sale.setTotals(new BigDecimal("200.00"), new BigDecimal("27.00"), new BigDecimal("20.00"), new BigDecimal("207.00"));
        txns.add(sale);
        lines.add(PosTransactionItem.create(sale.getId(), tenant.getValue(), catalogueId, "Widget", null,
                new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));
        return sale;
    }

    private TransactionResponse refund(PosTransaction sale, String qty) {
        PosTransactionItem line = lines.stream().filter(l -> l.getTransactionId().equals(sale.getId())).findFirst().orElseThrow();
        return service.processRefund(tenant, sale.getId(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line.getId(), new BigDecimal(qty))), null, "Faulty", null));
    }

    @Test
    void partialRefundOfADiscountedSale_returnsHalfOfWhatWasPaid() {
        PosTransaction sale = discountedSale(null);

        TransactionResponse r = refund(sale, "1");

        assertThat(r.totalAmount()).isEqualByComparingTo("103.50"); // not 115.00
        assertThat(r.vatAmount()).isEqualByComparingTo("13.50");
    }

    @Test
    void refundsOfADiscountedSale_neverAddUpToMoreThanWasPaid() {
        PosTransaction sale = discountedSale(null);

        BigDecimal first = refund(sale, "1").totalAmount();
        BigDecimal second = refund(sale, "1").totalAmount();

        assertThat(first.add(second)).isEqualByComparingTo("207.00");
    }

    @Test
    void refundOfAnUndiscountedSale_isUnchanged() {
        PosTransaction sale = PosTransaction.create(tenant, "POS-000002", null, null, "CARD", null, null, null, null, user, "Ann", null);
        sale.setTotals(new BigDecimal("200.00"), new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("230.00"));
        txns.add(sale);
        lines.add(PosTransactionItem.create(sale.getId(), tenant.getValue(), null, "Widget", null,
                new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));

        assertThat(refund(sale, "1").totalAmount()).isEqualByComparingTo("115.00");
    }

    @Test
    void aCustomItemCannotBeRefundedMoreThanOnceOverTheSoldQuantity() {
        PosTransaction sale = discountedSale(null); // custom item: no catalogue id

        refund(sale, "2");

        assertThatThrownBy(() -> refund(sale, "1"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Cannot refund");
    }

    @Test
    void voidOfAPartlyRefundedSale_putsBackOnlyTheRest() {
        UUID cat = UUID.randomUUID();
        PosTransaction sale = discountedSale(cat);
        PosStockItem stock = PosStockItem.create(tenant, cat, new BigDecimal("8"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, null);
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, cat)).thenReturn(Optional.of(stock));
        refund(sale, "1");                                   // stock 8 -> 9 (one came back)

        service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Wrong customer"), user);

        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("10"); // 9 + the 1 not yet returned, not 9 + 2
    }

    @Test
    void aRefundCannotBeVoided() {
        PosTransaction sale = discountedSale(null);
        TransactionResponse r = refund(sale, "1");

        assertThatThrownBy(() -> service.voidTransaction(tenant, r.id(), new VoidTransactionRequest("Oops"), user))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("refund cannot be voided");
    }

    @Test
    void aFullyRefundedSaleCannotBeVoided() {
        PosTransaction sale = discountedSale(null);
        refund(sale, "2");

        assertThatThrownBy(() -> service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Oops"), user))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("fully refunded");
    }

    @Test
    void aSaleDiscountNoLongerChargesVatOnTheDiscount() {
        ProcessSaleRequest req = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Widget", new BigDecimal("2"), new BigDecimal("100.00"), null)),
                "CARD", null, null, null, new BigDecimal("10"), null, null);

        TransactionResponse r = service.processSale(tenant, user, "Ann", req);

        assertThat(r.vatAmount()).isEqualByComparingTo("27.00");
        assertThat(r.totalAmount()).isEqualByComparingTo("207.00"); // was 210.00
    }

    // ── Phase 1A-8 and 1A-9 ───────────────────────────────────────────────────

    private TransactionResponse refundAs(PosTransaction sale, String qty, boolean manager, String code) {
        PosTransactionItem line = lines.stream().filter(l -> l.getTransactionId().equals(sale.getId())).findFirst().orElseThrow();
        return service.processRefund(tenant, sale.getId(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line.getId(), new BigDecimal(qty))), null, "Faulty", code), manager);
    }

    @Test
    void refundLimit_off_anyoneMayRefundAnyAmount() {
        PosTransaction sale = discountedSale(null);

        assertThat(refundAs(sale, "2", false, null).totalAmount()).isEqualByComparingTo("207.00");
    }

    @Test
    void refundLimit_on_aSellerWithoutManagerRightsIsStoppedAboveTheLimit_andNothingIsSaved() {
        PosTransaction sale = discountedSale(null);
        when(posSettingsService.refundLimit(tenant)).thenReturn(new BigDecimal("100.00"));

        assertThatThrownBy(() -> refundAs(sale, "1", false, null))   // 103.50
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("needs a manager");
        verify(trail, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void refundLimit_on_aManagerIsNotLimited() {
        PosTransaction sale = discountedSale(null);
        when(posSettingsService.refundLimit(tenant)).thenReturn(new BigDecimal("100.00"));

        assertThat(refundAs(sale, "2", true, null).totalAmount()).isEqualByComparingTo("207.00");
    }

    @Test
    void refund_withAnUnknownReasonCodeIsRefused() {
        PosTransaction sale = discountedSale(null);

        assertThatThrownBy(() -> refundAs(sale, "1", true, "because"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("reason code");
    }

    @Test
    void refund_isRecordedInTheAuditTrailWithItsReasonCode() {
        PosTransaction sale = discountedSale(null);

        refundAs(sale, "1", true, "FAULTY");

        @SuppressWarnings({"unchecked", "rawtypes"})
        org.mockito.ArgumentCaptor<java.util.Map<String, ?>> after = (org.mockito.ArgumentCaptor) org.mockito.ArgumentCaptor.forClass(java.util.Map.class);
        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("POS_REFUND"), org.mockito.ArgumentMatchers.eq("POS_TRANSACTION"),
                any(), org.mockito.ArgumentMatchers.isNull(), after.capture());
        java.util.Map<String, Object> logged = new java.util.HashMap<>(after.getValue());
        assertThat(logged).containsEntry("reasonCode", "FAULTY").containsEntry("original", "POS-000001");
    }

    @Test
    void void_isRecordedInTheAuditTrail() {
        PosTransaction sale = discountedSale(null);

        service.voidTransaction(tenant, sale.getId(), new VoidTransactionRequest("Wrong customer"), user);

        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("POS_VOID"), org.mockito.ArgumentMatchers.eq("POS_TRANSACTION"),
                org.mockito.ArgumentMatchers.eq(sale.getId()), org.mockito.ArgumentMatchers.isNull(), any());
    }

    @Test
    void sale_isRecordedInTheAuditTrail() {
        ProcessSaleRequest req = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Widget", BigDecimal.ONE, new BigDecimal("10.00"), null)),
                "CARD", null, null, null, null, null, null);

        service.processSale(tenant, user, "Ann", req);

        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("POS_SALE"), org.mockito.ArgumentMatchers.eq("POS_TRANSACTION"),
                any(), org.mockito.ArgumentMatchers.isNull(), any());
    }

    @Test
    void aSupervisorOverrideOfPriceControlIsRecorded() {
        when(posSettingsService.priceControl(tenant)).thenReturn(new PosSettingsService.PriceControl(true, BigDecimal.ZERO));
        ProcessSaleRequest req = new ProcessSaleRequest(null, null,
                List.of(new ProcessSaleRequest.SaleLineItem(null, "Custom job", BigDecimal.ONE, new BigDecimal("10.00"), null)),
                "CARD", null, null, null, null, null, null);

        service.processSale(tenant, user, "Sam", req, true);

        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("POS_PRICE_OVERRIDE"), any(), any(),
                org.mockito.ArgumentMatchers.isNull(), any());
    }
}
