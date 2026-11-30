package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.domain.model.PriceSheetRules.Row;

class PriceSheetRulesTest {
    private static Row row(String name, String category, String price, String vat, boolean exempt) {
        return new Row(name, "SKU-" + name, "each", category, price == null ? null : new BigDecimal(price), new BigDecimal(vat), exempt);
    }

    @Test
    void vatIsAddedOnlyWhenAskedAndNotForExemptItems() {
        assertThat(PriceSheetRules.printed(new BigDecimal("100.00"), new BigDecimal("15"), false, false)).isEqualTo(new BigDecimal("100.00"));
        assertThat(PriceSheetRules.printed(new BigDecimal("100.00"), new BigDecimal("15"), false, true)).isEqualTo(new BigDecimal("115.00"));
        assertThat(PriceSheetRules.printed(new BigDecimal("100.00"), new BigDecimal("15"), true, true)).isEqualTo(new BigDecimal("100.00"));
        assertThat(PriceSheetRules.printed(new BigDecimal("100.00"), new BigDecimal("0"), false, true)).isEqualTo(new BigDecimal("100.00"));
    }

    @Test
    void inclusivePricesRoundToTheCent() {
        assertThat(PriceSheetRules.printed(new BigDecimal("9.99"), new BigDecimal("15"), false, true)).isEqualTo(new BigDecimal("11.49"));
    }

    @Test
    void groupsAreAlphabeticalWithUncategorisedItemsLast() {
        var groups = PriceSheetRules.build(List.of(
                row("Zinc", null, "5", "15", false), row("Bolt", "Hardware", "2", "15", false),
                row("Adhesive", "Chemicals", "30", "15", false), row("Anchor", "Hardware", "4", "15", false)), false);
        assertThat(groups.stream().map(g -> g.heading()).toList()).isEqualTo(List.of("Chemicals", "Hardware", "Other items"));
        assertThat(groups.get(1).lines().stream().map(l -> l.name()).toList()).isEqualTo(List.of("Anchor", "Bolt"));
    }

    @Test
    void itemsWithNoPriceAreLeftOut() {
        var groups = PriceSheetRules.build(List.of(row("Free", "A", null, "15", false), row("Paid", "A", "1", "15", false)), false);
        assertThat(PriceSheetRules.count(groups)).isEqualTo(1);
    }

    @Test
    void thePrintedTextCarriesTheCurrencyAndTheVatChoice() {
        var inc = PriceSheetRules.build(List.of(row("Drill", "Tools", "100", "15", false)), true);
        var exc = PriceSheetRules.build(List.of(row("Drill", "Tools", "100", "15", false)), false);
        assertThat(inc.get(0).lines().get(0).priceText()).contains("115.00");
        assertThat(exc.get(0).lines().get(0).priceText()).contains("100.00");
    }
}
