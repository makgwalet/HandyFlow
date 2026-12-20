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
import za.co.handyflow.platform.pos.dto.TransactionResponse;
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * (Phase 2D disposition cases; same set-up as PosRefundVoidServiceTest.)
 * Refund and void rules (phase 1A-6 and 1A-7) through the service, with repositories replaced by small in-memory lists
 * so a refund created by the service is visible to the checks that follow it.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosDispositionRefundTest {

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

    private PosTransaction sale(UUID catalogueId) {
        PosTransaction sale = PosTransaction.create(tenant, "POS-000001", null, null, "CARD", null, null, null, null, user, "Ann", null);
        sale.setTotals(new BigDecimal("200.00"), new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("230.00"));
        txns.add(sale);
        lines.add(PosTransactionItem.create(sale.getId(), tenant.getValue(), catalogueId, "Widget", null,
                new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("15.00"), null));
        return sale;
    }

    private TransactionResponse refund(PosTransaction sale, String qty, String disposition) {
        PosTransactionItem line = lines.stream().filter(l -> l.getTransactionId().equals(sale.getId())).findFirst().orElseThrow();
        return service.processRefund(tenant, sale.getId(), user, "Ann", new ProcessRefundRequest(
                List.of(new ProcessRefundRequest.RefundLine(line.getId(), new BigDecimal(qty), disposition)), null, "Faulty", null));
    }

    private PosStockItem stockOf(UUID cat, String qty) {
        PosStockItem s = PosStockItem.create(tenant, cat, new BigDecimal(qty), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, null);
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, cat)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void noDispositionPutsTheItemBackOnTheShelfAsBefore() {
        UUID cat = UUID.randomUUID();
        PosStockItem stock = stockOf(cat, "8");
        refund(sale(cat), "1", null);
        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("9");
    }

    @Test
    void aDamagedReturnIsRefundedButNeverPutBackOnTheShelf() {
        UUID cat = UUID.randomUUID();
        PosStockItem stock = stockOf(cat, "8");

        TransactionResponse r = refund(sale(cat), "1", "DAMAGED");

        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("8");
        assertThat(r.totalAmount()).isEqualByComparingTo("115.00");                   // the customer still gets their money back
        assertThat(lines.stream().filter(l -> l.getOriginalItemId() != null).findFirst().orElseThrow().getDisposition()).isEqualTo("DAMAGED");
    }

    @Test
    void theChoiceIsKeptOnTheRefundLine() {
        refund(sale(null), "1", "RESELLABLE");
        assertThat(lines.stream().filter(l -> l.getOriginalItemId() != null).findFirst().orElseThrow().getDisposition()).isEqualTo("RESELLABLE");
    }

    @Test
    void anUnknownDispositionIsRefusedAndNothingIsWritten() {
        UUID cat = UUID.randomUUID();
        PosStockItem stock = stockOf(cat, "8");
        PosTransaction s = sale(cat);
        assertThatThrownBy(() -> refund(s, "1", "BROKEN")).isInstanceOf(BusinessException.class).hasMessageContaining("RESELLABLE");
        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("8");
        assertThat(lines.stream().filter(l -> l.getOriginalItemId() != null)).isEmpty();
    }

    @Test
    void aVoidAfterADamagedRefundPutsBackOnlyWhatWasNeverReturned() {
        UUID cat = UUID.randomUUID();
        PosStockItem stock = stockOf(cat, "8");
        PosTransaction s = sale(cat);
        refund(s, "1", "DAMAGED");                                                   // stock stays 8; one unit written off

        service.voidTransaction(tenant, s.getId(), new za.co.handyflow.platform.pos.dto.VoidTransactionRequest("Wrong customer"), user);

        assertThat(stock.getQtyOnHand()).isEqualByComparingTo("9");                  // only the one unit not yet returned
    }
}
