package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import za.co.handyflow.platform.pos.domain.model.PosStockItem;
import za.co.handyflow.platform.pos.domain.model.PosStockMovement;
import za.co.handyflow.platform.pos.domain.repository.PosStockItemRepository;
import za.co.handyflow.platform.pos.domain.repository.PosStockMovementRepository;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.TenantId;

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

/** The stock port's legacy implementation: the behaviour that used to live inline in PosService. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LegacyPosStockTest {

    @Mock PosStockItemRepository stockItemRepo;
    @Mock PosStockMovementRepository movementRepo;

    private final TenantId tenant = TenantId.generate();
    private final UUID user = UUID.randomUUID();
    private final UUID cat = UUID.randomUUID();
    private final List<PosStockItem> lowAlerts = new ArrayList<>();

    private LegacyPosStock port() {
        return new LegacyPosStock(stockItemRepo, movementRepo, (t, item) -> lowAlerts.add(item));
    }

    private PosStockItem stock(String onHand, String reorderLevel) {
        PosStockItem s = PosStockItem.create(tenant, cat, new BigDecimal(onHand),
                new BigDecimal(reorderLevel), BigDecimal.ZERO, BigDecimal.TEN, null);
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, cat)).thenReturn(Optional.of(s));
        return s;
    }

    private static PosStockPort.Line line(UUID c, String q) { return new PosStockPort.Line(c, new BigDecimal(q)); }

    @Test void shortStockIsRefusedWithTheItemNameAndWritesNothing() {
        stock("3", "0");
        assertThatThrownBy(() -> port().checkSale(tenant, List.of(line(cat, "5")), id -> "Widget"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Insufficient stock for 'Widget'. Available: 3, requested: 5");
        verify(stockItemRepo, never()).save(any());
        verify(movementRepo, never()).save(any());
    }

    @Test void openItemsAndUntrackedItemsAreNotChecked() {
        PosStockItem s = stock("0", "0");
        // untracked: reflect via a second item that has no stock row at all
        UUID other = UUID.randomUUID();
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, other)).thenReturn(Optional.empty());
        PosStockPort.SalePlan plan = port().checkSale(tenant,
                List.of(line(null, "9"), line(other, "9")), id -> "x");
        port().issueSale(tenant, plan, UUID.randomUUID(), "POS-000001", user);
        assertThat(s.getQtyOnHand()).isEqualByComparingTo("0");
        verify(movementRepo, never()).save(any());
    }

    @Test void saleTakesStockOutAndWritesOneSaleMovement() {
        PosStockItem s = stock("10", "0");
        UUID txn = UUID.randomUUID();
        LegacyPosStock p = port();
        p.issueSale(tenant, p.checkSale(tenant, List.of(line(cat, "2")), id -> "W"), txn, "POS-000007", user);

        assertThat(s.getQtyOnHand()).isEqualByComparingTo("8");
        ArgumentCaptor<PosStockMovement> m = ArgumentCaptor.forClass(PosStockMovement.class);
        verify(movementRepo).save(m.capture());
        assertThat(m.getValue().getMovementType()).isEqualTo("SALE");
        assertThat(m.getValue().getQtyChange()).isEqualByComparingTo("-2");
        assertThat(m.getValue().getQtyBefore()).isEqualByComparingTo("10");
        assertThat(m.getValue().getQtyAfter()).isEqualByComparingTo("8");
        assertThat(m.getValue().getNotes()).isEqualTo("POS Sale POS-000007");
    }

    @Test void lowStockAlertFiresOnlyWhenTheSaleCrossesTheLevel() {
        PosStockItem s = stock("4", "3");
        LegacyPosStock p = port();
        p.issueSale(tenant, p.checkSale(tenant, List.of(line(cat, "1")), id -> "W"), UUID.randomUUID(), "A", user); // 4 to 3: crosses
        p.issueSale(tenant, p.checkSale(tenant, List.of(line(cat, "1")), id -> "W"), UUID.randomUUID(), "B", user); // 3 to 2: already low
        assertThat(lowAlerts).containsExactly(s);
    }

    @Test void refundAndVoidPutStockBackWithTheirOwnReferenceTypes() {
        PosStockItem s = stock("5", "0");
        LegacyPosStock p = port();
        p.returnForRefund(tenant, List.of(line(cat, "1")), UUID.randomUUID(), UUID.randomUUID(), "REF-1", "POS-000007", user);
        p.returnForVoid(tenant, List.of(line(cat, "2")), UUID.randomUUID(), "POS-000008", "mistake", user);

        assertThat(s.getQtyOnHand()).isEqualByComparingTo("8");
        ArgumentCaptor<PosStockMovement> m = ArgumentCaptor.forClass(PosStockMovement.class);
        verify(movementRepo, org.mockito.Mockito.times(2)).save(m.capture());
        assertThat(m.getAllValues()).extracting(PosStockMovement::getReferenceType).containsExactly("REFUND", "VOID");
        assertThat(m.getAllValues()).extracting(PosStockMovement::getNotes)
                .containsExactly("Refund REF-1 against POS-000007", "Void of POS-000008: mistake");
    }

    @Test void returnsForAnOpenItemOrAnItemWithNoStockRowDoNothing() {
        when(stockItemRepo.findByTenantIdAndCatalogueItemId(tenant, cat)).thenReturn(Optional.empty());
        port().returnForRefund(tenant, List.of(line(null, "1")), UUID.randomUUID(), UUID.randomUUID(), "R", "O", user);
        port().returnForVoid(tenant, List.of(line(cat, "1")), UUID.randomUUID(), "O", "r", user);
        verify(movementRepo, never()).save(any());
    }

    @Test void aShortSaleThatMustBeRecordedPassesWritesTheShortageAndTakesStockBelowZero() {
        PosStockItem item = stock("3", "0");
        List<String> shortages = new ArrayList<>();
        PosStockPort.SalePlan plan = port().checkSale(tenant, List.of(line(cat, "5")), id -> "Widget", shortages);
        assertThat(shortages).containsExactly("Insufficient stock for 'Widget'. Available: 3, requested: 5");
        port().issueSale(tenant, plan, UUID.randomUUID(), "POS-9", user);
        assertThat(item.getQtyOnHand()).isEqualByComparingTo("-2");
    }

    @Test void withNoShortageListTheFourArgumentCheckRefusesJustAsBefore() {
        stock("3", "0");
        assertThatThrownBy(() -> port().checkSale(tenant, List.of(line(cat, "5")), id -> "Widget", null))
                .isInstanceOf(BusinessException.class).hasMessage("Insufficient stock for 'Widget'. Available: 3, requested: 5");
    }

    @Test void anOfflineSaleWithEnoughStockReportsNoShortage() {
        stock("10", "0");
        List<String> shortages = new ArrayList<>();
        port().checkSale(tenant, List.of(line(cat, "5")), id -> "Widget", shortages);
        assertThat(shortages).isEmpty();
    }
}
