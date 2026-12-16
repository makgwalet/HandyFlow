package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.supplychain.application.InsufficientStockException;
import za.co.handyflow.platform.supplychain.application.StockFacade;
import za.co.handyflow.platform.supplychain.application.StockFacade.Line;
import za.co.handyflow.platform.supplychain.domain.model.ScInventory;
import za.co.handyflow.platform.supplychain.domain.model.ScStockMovement;
import za.co.handyflow.platform.supplychain.domain.repository.ScInventoryRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockLocationRepository;
import za.co.handyflow.platform.supplychain.domain.repository.ScStockMovementRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StockFacadeImplTest {

    @Mock ScInventoryRepository inventoryRepo;
    @Mock ScStockMovementRepository movementRepo;
    @Mock ScStockLocationRepository locationRepo;

    private StockFacadeImpl facade;
    private final TenantId tenant = TenantId.generate();
    private final UUID loc = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();
    private final UUID itemA = new UUID(0, 1);
    private final UUID itemB = new UUID(0, 2);
    private final List<ScStockMovement> saved = new ArrayList<>();

    @BeforeEach void setUp() {
        facade = new StockFacadeImpl(inventoryRepo, movementRepo, locationRepo);
        when(movementRepo.save(any())).thenAnswer(i -> { saved.add(i.getArgument(0)); return i.getArgument(0); });
        when(movementRepo.findOneByReference(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
    }

    private ScInventory stock(UUID item, String onHand, String cost) {
        ScInventory inv = ScInventory.create(tenant.getValue(), loc, item);
        inv.adjustQty(new BigDecimal(onHand), new BigDecimal(cost));
        when(inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tenant.getValue(), loc, item)).thenReturn(Optional.of(inv));
        return inv;
    }

    @Test void aShortLineRefusesTheWholeSaleAndWritesNothing() {
        ScInventory a = stock(itemA, "10", "5.00");
        stock(itemB, "1", "2.00");
        assertThatThrownBy(() -> facade.issueForSale(tenant, loc, UUID.randomUUID(), "POS-1",
                List.of(new Line(itemA, new BigDecimal("2")), new Line(itemB, new BigDecimal("3"))), false, user, "Ann"))
                .isInstanceOfSatisfying(InsufficientStockException.class,
                        e -> assertThat(e.getShortages()).hasSize(1));
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("10");
        verify(movementRepo, never()).save(any());
    }

    @Test void aSaleTakesStockOutAtTheAverageCostAndWritesOneSaleMovementPerItem() {
        ScInventory a = stock(itemA, "10", "5.00");
        UUID sale = UUID.randomUUID();
        List<StockFacade.Issued> out = facade.issueForSale(tenant, loc, sale, "POS-2",
                List.of(new Line(itemA, new BigDecimal("1")), new Line(itemA, new BigDecimal("1.5"))), false, user, "Ann");
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("7.5");
        assertThat(out).singleElement().satisfies(i -> {
            assertThat(i.qty()).isEqualByComparingTo("2.5");
            assertThat(i.unitCost()).isEqualByComparingTo("5.00");
        });
        assertThat(saved).singleElement().satisfies(m -> {
            assertThat(m.getMovementType()).isEqualTo("SALE");
            assertThat(m.getReferenceType()).isEqualTo("POS_SALE");
            assertThat(m.getQtyChange()).isEqualByComparingTo("-2.5");
        });
    }

    @Test void aReplayedSaleWritesNothingMoreAndReturnsTheEarlierResult() {
        ScInventory a = stock(itemA, "10", "5.00");
        UUID sale = UUID.randomUUID();
        facade.issueForSale(tenant, loc, sale, "POS-3", List.of(new Line(itemA, new BigDecimal("2"))), false, user, "Ann");
        ScStockMovement first = saved.get(0);
        when(movementRepo.findOneByReference(eq(tenant.getValue()), eq(a.getId()), eq("POS_SALE"), eq(sale), eq("SALE")))
                .thenReturn(Optional.of(first));
        saved.clear();

        List<StockFacade.Issued> again = facade.issueForSale(tenant, loc, sale, "POS-3",
                List.of(new Line(itemA, new BigDecimal("2"))), false, user, "Ann");

        assertThat(saved).isEmpty();
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("8");
        assertThat(again).singleElement().satisfies(i -> assertThat(i.qty()).isEqualByComparingTo("2"));
    }

    @Test void aReturnPutsStockBackAtTheOriginalSaleCostAndIsNotRepeated() {
        ScInventory a = stock(itemA, "10", "5.00");
        UUID sale = UUID.randomUUID();
        UUID refund = UUID.randomUUID();
        ScStockMovement original = ScStockMovement.record(tenant.getValue(), a, "SALE", new BigDecimal("-1"),
                new BigDecimal("4.00"), "POS_SALE", sale, "POS-4", user, "Ann");
        when(movementRepo.findOneByReference(tenant.getValue(), a.getId(), "POS_SALE", sale, "SALE")).thenReturn(Optional.of(original));

        facade.returnToStock(tenant, loc, StockFacade.ReturnKind.REFUND, refund, "REF-1", sale,
                List.of(new Line(itemA, BigDecimal.ONE)), StockFacade.Disposition.RESELLABLE, user, "Ann");
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("11");
        assertThat(saved).singleElement().satisfies(m -> {
            assertThat(m.getMovementType()).isEqualTo("RETURN_IN");
            assertThat(m.getUnitCost()).isEqualByComparingTo("4.00");
            assertThat(m.getReferenceType()).isEqualTo("POS_REFUND");
        });

        when(movementRepo.findOneByReference(tenant.getValue(), a.getId(), "POS_REFUND", refund, "RETURN_IN"))
                .thenReturn(Optional.of(saved.get(0)));
        saved.clear();
        facade.returnToStock(tenant, loc, StockFacade.ReturnKind.REFUND, refund, "REF-1", sale,
                List.of(new Line(itemA, BigDecimal.ONE)), StockFacade.Disposition.RESELLABLE, user, "Ann");
        assertThat(saved).isEmpty();
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("11");
    }

    @Test void aDamagedReturnIsReceivedAndWrittenOff() {
        ScInventory a = stock(itemA, "10", "5.00");
        facade.returnToStock(tenant, loc, StockFacade.ReturnKind.VOID, UUID.randomUUID(), "VOID-1", null,
                List.of(new Line(itemA, new BigDecimal("2"))), StockFacade.Disposition.DAMAGED, user, "Ann");
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("10");
        assertThat(saved).extracting(ScStockMovement::getMovementType).containsExactly("RETURN_IN", "WASTE");
    }

    @Test void openingBalancesAreWrittenOncePerItemAndNeverAddedToExistingStock() {
        ScInventory empty = ScInventory.create(tenant.getValue(), loc, itemA);
        when(inventoryRepo.lockByTenantIdAndLocationIdAndCatalogueItemId(tenant.getValue(), loc, itemA)).thenReturn(Optional.of(empty));
        ScInventory held = stock(itemB, "4", "1.00");

        StockFacade.OpeningResult r = facade.openBalances(tenant, loc, List.of(
                new StockFacade.OpeningLine(itemA, new BigDecimal("10"), new BigDecimal("5.00"), new BigDecimal("2"), new BigDecimal("6")),
                new StockFacade.OpeningLine(itemB, new BigDecimal("7"), new BigDecimal("1.00"), null, null)), user, null);

        assertThat(r.applied()).isEqualTo(1);
        assertThat(r.conflicts()).containsExactly(itemB);
        assertThat(empty.getQtyOnHand()).isEqualByComparingTo("10");
        assertThat(held.getQtyOnHand()).isEqualByComparingTo("4");
        assertThat(saved).singleElement().satisfies(m -> {
            assertThat(m.getMovementType()).isEqualTo("OPENING");
            assertThat(m.getReferenceType()).isEqualTo("POS_MIGRATION");
        });
    }

    @Test void anItemOpenedBeforeIsSkippedOnARepeatRun() {
        ScInventory a = stock(itemA, "10", "5.00");
        ScStockMovement earlier = ScStockMovement.record(tenant.getValue(), a, "OPENING", BigDecimal.TEN,
                new BigDecimal("5.00"), "POS_MIGRATION", itemA, "POS stock migration", user, null);
        when(movementRepo.findOneByReference(tenant.getValue(), a.getId(), "POS_MIGRATION", itemA, "OPENING"))
                .thenReturn(Optional.of(earlier));

        StockFacade.OpeningResult r = facade.openBalances(tenant, loc, List.of(
                new StockFacade.OpeningLine(itemA, BigDecimal.TEN, new BigDecimal("5.00"), null, null)), user, null);

        assertThat(r.alreadyDone()).isEqualTo(1);
        assertThat(r.applied()).isZero();
        assertThat(saved).isEmpty();
        assertThat(a.getQtyOnHand()).isEqualByComparingTo("10");
    }

    @Test void stockAtMapsEachRecordAndFlagsLowOnes() {
        ScInventory low = stock(itemA, "2", "4.00");
        low.setReorderLevels(new BigDecimal("3"), new BigDecimal("10"));
        ScInventory fine = stock(itemB, "9", "1.00");
        when(inventoryRepo.findByTenantIdAndLocation(tenant.getValue(), loc)).thenReturn(List.of(low, fine));

        List<StockFacade.StockRow> rows = facade.stockAt(tenant, loc);

        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).isLow()).isTrue();
        assertThat(rows.get(1).isLow()).isFalse();
        assertThat(rows.get(0).avgCost()).isEqualByComparingTo("4.00");
    }

    @Test void movementsOfAnotherTenantsRecordAreAbsent() {
        when(inventoryRepo.findByTenantIdAndId(tenant.getValue(), itemA)).thenReturn(Optional.empty());
        assertThat(facade.movements(tenant, itemA, 50)).isEmpty();
        verify(movementRepo, never()).findByInventoryId(any(), any());
    }
}
