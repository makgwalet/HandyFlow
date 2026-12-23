package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.warehousing.domain.model.WhseInventory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Safety checks the plan asked for (section 10), the parts that can be checked without a database: the last unit cannot be
 * promised twice, the database and the entity both guard it, and the nightly accrual covers a weekend and a missed night.
 * What these do NOT prove: two real transactions racing on one row. That needs a database and is still open.
 */
class WhseLedgerSafetyTest {

    private static WhseInventory position(String onHand) {
        WhseInventory inv = WhseInventory.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        inv.increaseOnHand(new BigDecimal(onHand));
        return inv;
    }

    private static int count(String text, String needle) {
        int n = 0, at = 0;
        while ((at = text.indexOf(needle, at)) > -1) { n++; at += needle.length(); }
        return n;
    }

    @Test
    void theLastUnitCanBePromisedOnlyOnce() {
        WhseInventory inv = position("1");
        inv.allocate(BigDecimal.ONE);
        boolean refused = false;
        try { inv.allocate(BigDecimal.ONE); } catch (IllegalStateException e) { refused = true; }
        assertThat(refused).isTrue();
        assertThat(inv.getQtyAllocated().compareTo(BigDecimal.ONE) == 0).isTrue();
        assertThat(inv.available().signum() == 0).isTrue();
    }

    @Test
    void aReleasedUnitCanBePromisedAgainButNoMoreThanWasReleased() {
        WhseInventory inv = position("2");
        inv.allocate(new BigDecimal("2"));
        inv.deallocate(BigDecimal.ONE);
        inv.allocate(BigDecimal.ONE);
        boolean refused = false;
        try { inv.allocate(BigDecimal.ONE); } catch (IllegalStateException e) { refused = true; }
        assertThat(refused).isTrue();
    }

    @Test
    void theDatabaseRefusesAllocatingMoreThanIsOnHandEvenIfTwoRequestsRace() throws IOException {
        String ddl = Files.readString(Path.of("src/main/resources/db/migration/V258__warehousing_module.sql"));
        assertThat(ddl.contains("CHECK (qty_on_hand >= 0 AND qty_allocated >= 0 AND qty_allocated <= qty_on_hand)")).isTrue();
    }

    @Test
    void theEntityCarriesAVersionSoTwoWritersCannotBothWin() throws IOException {
        String entity = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/domain/model/WhseInventory.java"));
        int at = entity.indexOf("@Version");
        assertThat(at > -1).isTrue();
        assertThat(entity.substring(at, Math.min(entity.length(), at + 120)).contains("version")).isTrue();
    }

    @Test
    void thePositionIsChangedOnlyThroughTheInventoryService() throws IOException {
        // Every allocation goes through WhseInventoryService, which writes the allocation event with it.
        String svc = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/application/internal/WhseInventoryService.java"));
        assertThat(count(svc, "inv.allocate(qty);") > 0).isTrue();
        assertThat(count(svc, "recordAllocation(tenantId, inv, WhseAllocationEvent.ALLOCATE")).isEqualTo(count(svc, "inv.allocate(qty);"));
    }

    @Test
    void aMondayRunCoversFridaySaturdayAndSundayOldestFirst() {
        LocalDate sunday = LocalDate.of(2026, 12, 20);
        assertThat(sunday.getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        List<LocalDate> days = WhseStorageAccrualScheduler.daysToCheck(sunday);
        assertThat(days).containsExactly(LocalDate.of(2026, 12, 18), LocalDate.of(2026, 12, 19), LocalDate.of(2026, 12, 20));
    }

    @Test
    void theCatchUpWindowIsThreeNightsSoALongerOutageLeavesAHoleToBackFillByHand() {
        LocalDate yesterday = LocalDate.of(2026, 12, 20);
        List<LocalDate> days = WhseStorageAccrualScheduler.daysToCheck(yesterday);
        assertThat(days.size()).isEqualTo(WhseStorageAccrualScheduler.CATCH_UP_DAYS);
        assertThat(days.contains(yesterday.minusDays(WhseStorageAccrualScheduler.CATCH_UP_DAYS))).isFalse();
    }

    @Test
    void theAccrualQuantityComesFromTheLedgerNotTodaysBalance() throws IOException {
        String repo = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/warehousing/domain/repository/WhseStorageAccrualRepository.java"));
        assertThat(repo.contains("FROM whse_stock_movements")).isTrue();
    }
}
