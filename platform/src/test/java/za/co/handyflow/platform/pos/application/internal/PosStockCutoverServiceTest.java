package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.pos.domain.model.PosCashSession;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.repository.PosCashSessionRepository;
import za.co.handyflow.platform.pos.domain.repository.PosStockItemRepository;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosStockCutoverServiceTest {

    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosCashSessionRepository cashSessionRepo;
    @Mock JdbcTemplate jdbc;
    @Mock CatalogueFacade catalogue;
    @Mock StockFacade stockFacade;
    @Mock PosSettingsService settings;
    @Mock AuditTrailFacade trail;

    private PosStockCutoverService service;
    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final UUID cat = UUID.randomUUID();
    private final UUID loc = UUID.randomUUID();
    private String source = "POS";

    @BeforeEach void setUp() {
        service = new PosStockCutoverService(stockItemRepo, cashSessionRepo, jdbc, catalogue, stockFacade, settings, trail);
        when(settings.stockSource(tenant)).thenAnswer(i -> source);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(tenant.getValue()))).thenReturn(0);
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.empty());
        when(catalogue.findItemById(tenant, cat)).thenReturn(Optional.of(new CatalogueItemSummary(
                cat, "Widget", null, "each", BigDecimal.TEN, BigDecimal.ZERO, null, null, null, "PRODUCT", "ACTIVE", false)));
        when(stockFacade.existingStoreLocation(tenant)).thenReturn(Optional.empty());
        when(stockFacade.storeLocation(tenant)).thenReturn(loc);
    }

    private void posStock(String qty) {
        PosStockItem s = PosStockItem.create(tenant, cat, new BigDecimal(qty), new BigDecimal("2"), new BigDecimal("6"),
                new BigDecimal("4.50"), null);
        when(stockItemRepo.findAllForTenant(tenant)).thenReturn(List.of(s));
    }

    @Test void theReportChangesNothing() {
        posStock("5");
        var report = service.report(tenant);
        assertThat(report.stockSource()).isEqualTo("POS");
        assertThat(report.rows()).singleElement().satisfies(r -> assertThat(r.difference()).isEqualByComparingTo("5"));
        verify(stockFacade, never()).openBalances(any(), any(), any(), any(), any());
        verify(settings, never()).setStockSource(any(), anyString());
    }

    @Test void copyWritesOneOpeningLineWithCostAndReorderLevels() {
        posStock("5");
        when(stockFacade.openBalances(any(), any(), any(), any(), any())).thenReturn(new StockFacade.OpeningResult(1, 0, List.of()));
        var result = service.copyBalances(tenant, user);
        assertThat(result.applied()).isEqualTo(1);
        verify(stockFacade).openBalances(eq(tenant), eq(loc), org.mockito.ArgumentMatchers.argThat(lines ->
                lines.size() == 1 && lines.get(0).qty().compareTo(new BigDecimal("5")) == 0
                        && lines.get(0).unitCost().compareTo(new BigDecimal("4.50")) == 0
                        && lines.get(0).reorderLevel().compareTo(new BigDecimal("2")) == 0), eq(user), any());
        verify(trail).record(eq(tenant), eq("POS_STOCK_BALANCES_COPIED"), anyString(), any(), any(), any());
    }

    @Test void copyIsRefusedWhileAnItemHasANegativeBalance() {
        posStock("-1");
        assertThatThrownBy(() -> service.copyBalances(tenant, user)).isInstanceOf(BusinessException.class);
        verify(stockFacade, never()).openBalances(any(), any(), any(), any(), any());
    }

    @Test void switchIsRefusedWhileBalancesDiffer() {
        posStock("5");
        assertThatThrownBy(() -> service.switchToSupplyChain(tenant, user))
                .isInstanceOf(BusinessException.class).hasMessageContaining("do not match");
        verify(settings, never()).setStockSource(any(), anyString());
    }

    @Test void switchIsRefusedWhileACashSessionIsOpen() {
        posStock("0");
        when(cashSessionRepo.findOpenSession(tenant)).thenReturn(Optional.of(mock(PosCashSession.class)));
        assertThatThrownBy(() -> service.switchToSupplyChain(tenant, user))
                .isInstanceOf(BusinessException.class).hasMessageContaining("cash session");
    }

    @Test void switchSucceedsWhenEverythingMatchesAndIsAudited() {
        posStock("5");
        when(stockFacade.existingStoreLocation(tenant)).thenReturn(Optional.of(loc));
        when(stockFacade.availability(eq(tenant), eq(loc), any())).thenReturn(
                java.util.Map.of(cat, new StockFacade.Availability(cat, new BigDecimal("5"), BigDecimal.ONE)));
        service.switchToSupplyChain(tenant, user);
        verify(settings).setStockSource(tenant, "SUPPLYCHAIN");
        verify(trail).record(eq(tenant), eq("POS_STOCK_SOURCE_CHANGED"), anyString(), any(), any(), any());
    }

    @Test void revertIsRefusedOnceSalesHaveMovedSupplyChainStock() {
        source = "SUPPLYCHAIN";
        when(stockFacade.hasPosMovements(tenant)).thenReturn(true);
        assertThatThrownBy(() -> service.revertToPos(tenant, user)).isInstanceOf(BusinessException.class);
        verify(settings, never()).setStockSource(any(), anyString());
    }

    @Test void revertWorksBeforeTheFirstSale() {
        source = "SUPPLYCHAIN";
        when(stockFacade.hasPosMovements(tenant)).thenReturn(false);
        when(stockItemRepo.findAllForTenant(tenant)).thenReturn(List.of());
        service.revertToPos(tenant, user);
        verify(settings).setStockSource(tenant, "POS");
    }

    @Test void copyAndSwitchAreRefusedWhenAlreadyOnSupplyChain() {
        source = "SUPPLYCHAIN";
        assertThatThrownBy(() -> service.copyBalances(tenant, user)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.switchToSupplyChain(tenant, user)).isInstanceOf(BusinessException.class);
    }
}
