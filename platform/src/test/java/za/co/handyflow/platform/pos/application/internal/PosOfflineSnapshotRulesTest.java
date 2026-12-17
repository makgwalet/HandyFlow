package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSnapshotRules.Line;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosOfflineSnapshotRulesTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Line line(UUID id, String price) { return new Line(id, "Item", "S", "600", new BigDecimal(price), new BigDecimal("15.00"), "STANDARD"); }

    @Test void onlyPricedCatalogueItemsAreSellable() {
        assertThat(PosOfflineSnapshotRules.sellable(A, new BigDecimal("1.00"))).isTrue();
        assertThat(PosOfflineSnapshotRules.sellable(null, new BigDecimal("1.00"))).isFalse();
        assertThat(PosOfflineSnapshotRules.sellable(A, null)).isFalse();
        assertThat(PosOfflineSnapshotRules.sellable(A, BigDecimal.ZERO)).isFalse();
    }

    @Test void theSameListGivesTheSameVersionInAnyOrderAndScale() {
        String v1 = PosOfflineSnapshotRules.version(List.of(line(A, "10.00"), line(B, "20.50")), true);
        String v2 = PosOfflineSnapshotRules.version(List.of(line(B, "20.5"), line(A, "10")), true);
        assertThat(v1).isEqualTo(v2).hasSize(16).matches("[0-9a-f]{16}");
    }

    @Test void aChangedPriceRateClassOrInclusiveSettingChangesTheVersion() {
        String base = PosOfflineSnapshotRules.version(List.of(line(A, "10.00")), true);
        assertThat(PosOfflineSnapshotRules.version(List.of(line(A, "10.01")), true)).isNotEqualTo(base);
        assertThat(PosOfflineSnapshotRules.version(List.of(line(A, "10.00")), false)).isNotEqualTo(base);
        assertThat(PosOfflineSnapshotRules.version(List.of(new Line(A, "Item", "S", "600", new BigDecimal("10.00"), BigDecimal.ZERO, "ZERO_RATED")), true)).isNotEqualTo(base);
        assertThat(PosOfflineSnapshotRules.version(List.of(line(A, "10.00"), line(B, "1")), true)).isNotEqualTo(base);
    }

    @Test void anEmptyListStillHasAVersion() {
        assertThat(PosOfflineSnapshotRules.version(List.of(), true)).hasSize(16);
    }
}
