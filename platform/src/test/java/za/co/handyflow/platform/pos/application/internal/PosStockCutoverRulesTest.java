package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosStockCutoverRules.Item;
import za.co.handyflow.platform.pos.dto.StockCutoverReport.Finding;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosStockCutoverRulesTest {

    private static BigDecimal n(String s) { return s == null ? null : new BigDecimal(s); }

    private static Item item(String posQty, String scQty) { return new Item(UUID.randomUUID(), "Widget", true, n(posQty), true, "PRODUCT", n(scQty)); }

    private static List<String> codes(List<Finding> f) { return f.stream().map(Finding::code).toList(); }

    @Test void aCleanTenantIsReady() {
        List<Finding> f = PosStockCutoverRules.findings(List.of(item("5", "5"), item("0", null)), 0, 0, false);
        assertThat(f).isEmpty();
        assertThat(PosStockCutoverRules.ready(f)).isTrue();
    }

    @Test void openDocumentsAndAnOpenSessionBlock() {
        List<Finding> f = PosStockCutoverRules.findings(List.of(), 2, 1, true);
        assertThat(codes(f)).containsExactly("OPEN_CASH_SESSION", "OPEN_ADJUSTMENTS", "OPEN_PURCHASE_ORDERS");
        assertThat(PosStockCutoverRules.ready(f)).isFalse();
        assertThat(PosStockCutoverRules.blocksCopy(f)).isFalse(); // these block the switch, not the copy
    }

    @Test void negativeMissingAndNonStockItemsBlockTheCopy() {
        Item negative = item("-1", null);
        Item missing = new Item(UUID.randomUUID(), "Gone", true, n("3"), false, null, null);
        Item service = new Item(UUID.randomUUID(), "Repair", true, n("2"), true, "SERVICE", null);
        List<Finding> f = PosStockCutoverRules.findings(List.of(negative, missing, service), 0, 0, false);
        assertThat(codes(f)).contains("NEGATIVE_BALANCE", "NOT_IN_CATALOGUE", "NON_STOCK_WITH_BALANCE");
        assertThat(PosStockCutoverRules.blocksCopy(f)).isTrue();
    }

    @Test void untrackedItemsAreIgnoredAndMissingOnesWithNoStockDoNotBlock() {
        Item untracked = new Item(UUID.randomUUID(), "Open", false, n("-9"), true, "PRODUCT", null);
        Item goneButEmpty = new Item(UUID.randomUUID(), "Gone", true, n("0"), false, null, null);
        assertThat(PosStockCutoverRules.findings(List.of(untracked, goneButEmpty), 0, 0, false)).isEmpty();
    }

    @Test void aDifferenceBlocksTheSwitchButNotTheCopy() {
        List<Finding> f = PosStockCutoverRules.findings(List.of(item("5", null), item("5", "3")), 0, 0, false);
        assertThat(codes(f)).containsExactly("RECONCILE_DIFFERENCE");
        assertThat(f.get(0).count()).isEqualTo(2);
        assertThat(PosStockCutoverRules.blocksCopy(f)).isFalse();
    }

    @Test void itemsWithNothingInPosAreNotComparedEvenIfSupplyChainHoldsStock() {
        assertThat(PosStockCutoverRules.findings(List.of(item("0", "7")), 0, 0, false)).isEmpty();
    }

    @Test void rowsListOnlyMovableItemsWithSomethingToShow() {
        Item moves = item("5", "2");
        Item empty = item("0", null);
        Item service = new Item(UUID.randomUUID(), "Repair", true, n("2"), true, "SERVICE", null);
        var rows = PosStockCutoverRules.rows(List.of(moves, empty, service));
        assertThat(rows).singleElement().satisfies(r -> assertThat(r.difference()).isEqualByComparingTo("3"));
    }

    @Test void stockTypesFollowTheDocumentedRule() {
        assertThat(PosStockTypes.isStock("PRODUCT")).isTrue();
        assertThat(PosStockTypes.isStock("consumable")).isTrue();
        assertThat(PosStockTypes.isStock(null)).isTrue();
        assertThat(PosStockTypes.isStock(" ")).isTrue();
        assertThat(PosStockTypes.isStock("SERVICE")).isFalse();
        assertThat(PosStockTypes.isStock("RENTAL")).isFalse();
    }
}
