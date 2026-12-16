package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosTransactionItem;
import za.co.handyflow.platform.pos.domain.repository.PosStockItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosStockMovementRepository;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Where a sale line's cost comes from (phase 2E): the POS stock item, or Supply Chain's average cost. Unknown stays unknown. */
class PosMarginCostTest {

    private final TenantId tenant = TenantId.generate();
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static PosStockItem stockItem(boolean tracked, String cost) {
        PosStockItem s = mock(PosStockItem.class);
        when(s.isTrackStock()).thenReturn(tracked);
        when(s.getCostPrice()).thenReturn(d(cost));
        return s;
    }

    @Test void posStockGivesTheCostOfTrackedItemsWithACostOnly() {
        PosStockItemRepository repo = mock(PosStockItemRepository.class);
        when(repo.findByTenantIdAndCatalogueItemId(tenant, a)).thenReturn(Optional.of(stockItem(true, "12.50")));
        when(repo.findByTenantIdAndCatalogueItemId(tenant, b)).thenReturn(Optional.of(stockItem(true, "0.00")));    // cost not set
        when(repo.findByTenantIdAndCatalogueItemId(tenant, c)).thenReturn(Optional.of(stockItem(false, "9.00")));   // not tracked
        LegacyPosStock port = new LegacyPosStock(repo, mock(PosStockMovementRepository.class), (t, i) -> {});

        Map<UUID, BigDecimal> costs = port.unitCosts(tenant, List.of(a, b, c));

        assertThat(costs).containsOnlyKeys(a);
        assertThat(costs.get(a)).isEqualByComparingTo("12.50");
    }

    @Test void supplyChainGivesItsAverageCostForStockItems() {
        StockFacade facade = mock(StockFacade.class);
        CatalogueFacade catalogue = mock(CatalogueFacade.class);
        UUID loc = UUID.randomUUID(), svc = UUID.randomUUID();
        when(facade.existingStoreLocation(tenant)).thenReturn(Optional.of(loc));
        when(catalogue.findItemById(tenant, a)).thenReturn(Optional.of(item(a, "PRODUCT")));
        when(catalogue.findItemById(tenant, svc)).thenReturn(Optional.of(item(svc, "SERVICE")));
        when(facade.stockOf(tenant, loc, a)).thenReturn(Optional.of(new StockFacade.StockRow(UUID.randomUUID(), a, d("5"), d("8.1234"),
                BigDecimal.ZERO, BigDecimal.ZERO, null, null)));
        SupplyChainStock port = new SupplyChainStock(facade, catalogue, t -> false);

        Map<UUID, BigDecimal> costs = port.unitCosts(tenant, List.of(a, svc));

        assertThat(costs).containsOnlyKeys(a);
        assertThat(costs.get(a)).isEqualByComparingTo("8.1234");
    }

    @Test void supplyChainWithNoStoreYetGivesNoCostsAndCreatesNothing() {
        StockFacade facade = mock(StockFacade.class);
        when(facade.existingStoreLocation(tenant)).thenReturn(Optional.empty());
        SupplyChainStock port = new SupplyChainStock(facade, mock(CatalogueFacade.class), t -> false);

        assertThat(port.unitCosts(tenant, List.of(a))).isEmpty();
        verify(facade, never()).storeLocation(any());
    }

    @Test void aSaleLineStartsWithUnknownCostAndKeepsWhatIsRecorded() {
        PosTransactionItem line = PosTransactionItem.create(UUID.randomUUID(), tenant.getValue(), null, "Widget", null,
                d("2"), d("100.00"), d("15.00"), null);
        assertThat(line.getUnitCost()).isNull();
        line.recordCost(d("60.0000"));
        assertThat(line.getUnitCost()).isEqualByComparingTo("60");
    }

    private static CatalogueItemSummary item(UUID id, String type) {
        return new CatalogueItemSummary(id, "Item", null, "each", BigDecimal.TEN, BigDecimal.ZERO, null, null, null, type, "ACTIVE", false);
    }
}
