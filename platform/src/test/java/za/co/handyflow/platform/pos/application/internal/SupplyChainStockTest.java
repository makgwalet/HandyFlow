package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.catalogue.CatalogueItemSummary;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.InsufficientStockException;
import za.co.handyflow.platform.supplychain.application.StockFacade;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SupplyChainStockTest {

    @Mock StockFacade facade;
    @Mock CatalogueFacade catalogue;

    private final TenantId tenant = TenantId.generate();
    private final UUID loc = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID product = UUID.randomUUID();
    private final UUID service = UUID.randomUUID();
    private boolean allowNegative = false;
    private SupplyChainStock port;

    @BeforeEach void setUp() {
        port = new SupplyChainStock(facade, catalogue, t -> allowNegative);
        when(facade.storeLocation(tenant)).thenReturn(loc);
        when(catalogue.findItemById(tenant, product)).thenReturn(Optional.of(item(product, "PRODUCT")));
        when(catalogue.findItemById(tenant, service)).thenReturn(Optional.of(item(service, "SERVICE")));
    }

    private static CatalogueItemSummary item(UUID id, String type) {
        return new CatalogueItemSummary(id, "Item", null, "each", BigDecimal.TEN, BigDecimal.ZERO,
                null, null, null, type, "ACTIVE", false);
    }

    private static PosStockPort.Line line(UUID id, String qty) { return new PosStockPort.Line(id, new BigDecimal(qty)); }

    private void onHand(String qty) {
        when(facade.availability(eq(tenant), eq(loc), any())).thenReturn(
                Map.of(product, new StockFacade.Availability(product, new BigDecimal(qty), BigDecimal.ONE)));
    }

    @Test void servicesAndOpenItemsAreNeverSentToSupplyChain() {
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(service, "3"), line(null, "1")), id -> "x");
        port.issueSale(tenant, plan, UUID.randomUUID(), "POS-1", user);
        verify(facade, never()).issueForSale(any(), any(), any(), any(), any(), anyBoolean(), any(), any());
        verify(facade, never()).availability(any(), any(), any());
    }

    @Test void shortStockIsRefusedWithTheSameWordingAsBefore() {
        onHand("3");
        assertThatThrownBy(() -> port.checkSale(tenant, List.of(line(product, "5")), id -> "Widget"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Insufficient stock for 'Widget'. Available: 3, requested: 5");
    }

    @Test void aProductWithNoStockRecordCountsAsZeroOnHand() {
        when(facade.availability(eq(tenant), eq(loc), any())).thenReturn(Map.of());
        assertThatThrownBy(() -> port.checkSale(tenant, List.of(line(product, "1")), id -> "Widget"))
                .hasMessage("Insufficient stock for 'Widget'. Available: 0, requested: 1");
    }

    @Test void sellingBelowZeroIsAllowedOnlyWhenTheTenantSaysSo() {
        allowNegative = true;
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(product, "5")), id -> "Widget");
        verify(facade, never()).availability(any(), any(), any());
        UUID sale = UUID.randomUUID();
        port.issueSale(tenant, plan, sale, "POS-2", user);
        verify(facade).issueForSale(eq(tenant), eq(loc), eq(sale), eq("POS-2"), any(), eq(true), eq(user), any());
    }

    @Test void aSaleIsIssuedWithTheCheckedLines() {
        onHand("10");
        UUID sale = UUID.randomUUID();
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(product, "2"), line(service, "1")), id -> "Widget");
        port.issueSale(tenant, plan, sale, "POS-3", user);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<StockFacade.Line>> lines = ArgumentCaptor.forClass(List.class);
        verify(facade).issueForSale(eq(tenant), eq(loc), eq(sale), eq("POS-3"), lines.capture(), eq(false), eq(user), any());
        assertThat(lines.getValue()).singleElement().satisfies(l -> {
            assertThat(l.catalogueItemId()).isEqualTo(product);
            assertThat(l.qty()).isEqualByComparingTo("2");
        });
    }

    @Test void aRaceLostAtWriteTimeBecomesTheSameBusinessError() {
        onHand("10");
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(product, "2")), id -> "Widget");
        when(facade.issueForSale(any(), any(), any(), any(), any(), anyBoolean(), any(), any())).thenThrow(
                new InsufficientStockException(List.of(new StockFacade.Shortage(product, BigDecimal.ONE, new BigDecimal("2")))));
        assertThatThrownBy(() -> port.issueSale(tenant, plan, UUID.randomUUID(), "POS-4", user))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Insufficient stock for 'Widget'. Available: 1, requested: 2");
    }

    @Test void refundAndVoidGoBackAsOneCallEachWithTheirKind() {
        UUID original = UUID.randomUUID();
        UUID refund = UUID.randomUUID();
        port.returnForRefund(tenant, List.of(line(product, "1"), line(service, "1")), original, refund, "REF-1", "POS-5", user);
        verify(facade).returnToStock(eq(tenant), eq(loc), eq(StockFacade.ReturnKind.REFUND), eq(refund), eq("REF-1"),
                eq(original), any(), eq(StockFacade.Disposition.RESELLABLE), eq(user), any());

        port.returnForVoid(tenant, List.of(line(product, "2")), original, "POS-5", "mistake", user);
        verify(facade).returnToStock(eq(tenant), eq(loc), eq(StockFacade.ReturnKind.VOID), eq(original), eq("POS-5"),
                eq(original), any(), eq(StockFacade.Disposition.RESELLABLE), eq(user), any());
    }

    @Test void aReturnOfOnlyServicesCallsNothing() {
        port.returnForRefund(tenant, List.of(line(service, "1")), UUID.randomUUID(), UUID.randomUUID(), "R", "O", user);
        verify(facade, never()).returnToStock(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    // ── Phase 2D: damaged returns ──────────────────────────────────────────────

    @Test void aRefundWithDamagedLinesSendsThemToSupplyChainAsDamagedAndTheRestAsResellable() {
        UUID other = UUID.randomUUID();
        when(catalogue.findItemById(tenant, other)).thenReturn(Optional.of(item(other, "PRODUCT")));
        UUID refundId = UUID.randomUUID(), original = UUID.randomUUID();

        port.returnForRefund(tenant, List.of(line(product, "1")), List.of(line(other, "2")), original, refundId, "POS-R1", "POS-1", user);

        verify(facade).returnToStock(eq(tenant), eq(loc), eq(StockFacade.ReturnKind.REFUND), eq(refundId), eq("POS-R1"), eq(original),
                eq(List.of(new StockFacade.Line(product, new BigDecimal("1")))), eq(StockFacade.Disposition.RESELLABLE), eq(user), any());
        verify(facade).returnToStock(eq(tenant), eq(loc), eq(StockFacade.ReturnKind.REFUND), eq(refundId), eq("POS-R1"), eq(original),
                eq(List.of(new StockFacade.Line(other, new BigDecimal("2")))), eq(StockFacade.Disposition.DAMAGED), eq(user), any());
    }

    @Test void aRefundWithNoDamagedLinesMakesNoDamagedCall() {
        port.returnForRefund(tenant, List.of(line(product, "1")), List.of(), UUID.randomUUID(), UUID.randomUUID(), "POS-R1", "POS-1", user);
        verify(facade, never()).returnToStock(any(), any(), any(), any(), any(), any(), any(), eq(StockFacade.Disposition.DAMAGED), any(), any());
    }

    @Test void damagedServicesAreNotSentToSupplyChain() {
        port.returnForRefund(tenant, List.of(), List.of(line(service, "1")), UUID.randomUUID(), UUID.randomUUID(), "POS-R1", "POS-1", user);
        verify(facade, never()).returnToStock(any(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test void aShortSaleThatMustBeRecordedPassesNotesTheShortageAndIsIssuedAllowingNegative() {
        onHand("3");
        java.util.List<String> shortages = new java.util.ArrayList<>();
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(product, "5")), id -> "Widget", shortages);
        assertThat(shortages).containsExactly("Insufficient stock for 'Widget'. Available: 3, requested: 5");
        UUID sale = UUID.randomUUID();
        port.issueSale(tenant, plan, sale, "POS-4", user);
        verify(facade).issueForSale(eq(tenant), eq(loc), eq(sale), eq("POS-4"), any(), eq(true), eq(user), any());
    }

    @Test void anOfflineSaleWithEnoughStockIsIssuedWithoutAllowingNegative() {
        onHand("10");
        java.util.List<String> shortages = new java.util.ArrayList<>();
        PosStockPort.SalePlan plan = port.checkSale(tenant, List.of(line(product, "2")), id -> "Widget", shortages);
        assertThat(shortages).isEmpty();
        port.issueSale(tenant, plan, UUID.randomUUID(), "POS-5", user);
        verify(facade).issueForSale(eq(tenant), eq(loc), any(), eq("POS-5"), any(), eq(false), eq(user), any());
    }

    @Test void withNoShortageListTheFourArgumentCheckRefusesJustAsBefore() {
        onHand("3");
        assertThatThrownBy(() -> port.checkSale(tenant, List.of(line(product, "5")), id -> "Widget", null))
                .isInstanceOf(BusinessException.class).hasMessage("Insufficient stock for 'Widget'. Available: 3, requested: 5");
    }
}
