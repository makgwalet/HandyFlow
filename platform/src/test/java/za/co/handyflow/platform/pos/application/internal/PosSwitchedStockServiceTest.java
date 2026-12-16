package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.repository.*;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** POS stock screens for a tenant that has been moved to Supply Chain stock (phase 1B-1e). Mocks only. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosSwitchedStockServiceTest {

    @Mock PosTransactionRepository transactionRepo;
    @Mock PosTransactionItemRepository transactionItemRepo;
    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;
    @Mock PosPurchaseOrderRepository purchaseOrderRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock PosStockAdjustmentRepository adjustmentRepo;
    @Mock CatalogueFacade catalogueFacade;
    @Mock VatRateProvider vatRateProvider;
    @Mock PosSettingsService posSettingsService;
    @Mock StockFacade stockFacade;

    @InjectMocks PosService service;

    private final TenantId tenant = TenantId.generate();
    private final UUID loc = UUID.randomUUID();
    private final UUID itemA = UUID.randomUUID();
    private final UUID itemB = UUID.randomUUID();
    private final UUID invA = UUID.randomUUID();
    private final UUID invB = UUID.randomUUID();

    @BeforeEach void setUp() {
        ReflectionTestUtils.setField(service, "stockFacade", stockFacade);
        when(posSettingsService.stockSource(tenant)).thenReturn("SUPPLYCHAIN");
        when(stockFacade.existingStoreLocation(tenant)).thenReturn(Optional.of(loc));
        when(stockFacade.stockAt(tenant, loc)).thenReturn(List.of(
                new StockFacade.StockRow(invA, itemA, new BigDecimal("2"), new BigDecimal("4.00"), new BigDecimal("3"), new BigDecimal("10"), "Bin 1", Instant.now()),
                new StockFacade.StockRow(invB, itemB, new BigDecimal("9"), new BigDecimal("1.00"), BigDecimal.ZERO, BigDecimal.ZERO, null, Instant.now().minusSeconds(60))));
        when(catalogueFacade.findItemById(tenant, itemA)).thenReturn(Optional.of(item(itemA, "Alpha", "111")));
        when(catalogueFacade.findItemById(tenant, itemB)).thenReturn(Optional.of(item(itemB, "Beta", "222")));
    }

    private static CatalogueItemSummary item(UUID id, String name, String barcode) {
        return new CatalogueItemSummary(id, name, null, "each", new BigDecimal("15.00"), BigDecimal.ZERO,
                null, "SKU-" + name, barcode, "PRODUCT", "ACTIVE", false);
    }

    @Test void theStockListComesFromSupplyChainNewestFirstWithCatalogueDetails() {
        var page = service.getStockItems(tenant, PageRequest.of(0, 10));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(r -> r.itemName()).containsExactly("Alpha", "Beta");
        var alpha = page.getContent().get(0);
        assertThat(alpha.id()).isEqualTo(invA);
        assertThat(alpha.qtyOnHand()).isEqualByComparingTo("2");
        assertThat(alpha.costPrice()).isEqualByComparingTo("4.00");
        assertThat(alpha.sellingPrice()).isEqualByComparingTo("15.00");
        assertThat(alpha.lowStock()).isTrue();
        verify(stockItemRepo, never()).findAll(tenant, PageRequest.of(0, 10));
    }

    @Test void onlyItemsAtOrBelowTheirReorderPointAreLow() {
        assertThat(service.getLowStockItems(tenant)).extracting(r -> r.itemName()).containsExactly("Alpha");
    }

    @Test void theDashboardCountsComeFromSupplyChain() {
        var summary = service.getSummary(tenant);
        assertThat(summary.totalStockItems()).isEqualTo(2);
        assertThat(summary.lowStockItems()).isEqualTo(1);
        assertThat(summary.pendingOrders()).isZero();
    }

    @Test void aBarcodeFindsTheStockRecordAndAnUnknownOneIsNotFound() {
        when(catalogueFacade.findItemByBarcode(tenant, "111")).thenReturn(Optional.of(item(itemA, "Alpha", "111")));
        when(stockFacade.stockOf(tenant, loc, itemA)).thenReturn(Optional.of(stockFacade.stockAt(tenant, loc).get(0)));
        assertThat(service.lookupByBarcode(tenant, "111").itemName()).isEqualTo("Alpha");
        when(catalogueFacade.findItemByBarcode(tenant, "999")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.lookupByBarcode(tenant, "999")).isInstanceOf(NotFoundException.class);
    }

    @Test void movementsComeFromSupplyChainAndAForeignRecordIsNotFound() {
        when(stockFacade.movements(tenant, invA, 200)).thenReturn(Optional.of(List.of(
                new StockFacade.MovementRow(UUID.randomUUID(), "SALE", new BigDecimal("-1"), new BigDecimal("3"), new BigDecimal("2"),
                        new BigDecimal("4.00"), "POS_SALE", UUID.randomUUID(), "POS-000001", "n", null, Instant.now()))));
        var movements = service.getStockMovements(tenant, invA);
        assertThat(movements).singleElement().satisfies(m -> {
            assertThat(m.movementType()).isEqualTo("SALE");
            assertThat(m.stockItemId()).isEqualTo(invA);
        });
        when(stockFacade.movements(tenant, invB, 200)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.getStockMovements(tenant, invB)).isInstanceOf(NotFoundException.class);
    }

    @Test void posOwnStockWritesAreRefusedWithAMessagePointingToSupplyChain() {
        UUID id = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        assertThatThrownBy(() -> service.createStockItem(tenant, null)).isInstanceOf(BusinessException.class).hasMessageContaining("Supply Chain");
        assertThatThrownBy(() -> service.updateStockItem(tenant, id, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createAdjustment(tenant, null, user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.applyAdjustment(tenant, id, user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.createPurchaseOrder(tenant, user, null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.receiveStock(tenant, id, null, user)).isInstanceOf(BusinessException.class);
        verify(stockItemRepo, never()).save(org.mockito.ArgumentMatchers.any());
    }
}
