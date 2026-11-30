package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PackRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void namesAreTidiedAndRequired() {
        assertThat(PackRules.name("  Box   of 12 ")).isEqualTo("Box of 12");
        assertThatThrownBy(() -> PackRules.name(" ")).hasMessageContaining("name");
        assertThatThrownBy(() -> PackRules.name("x".repeat(41))).hasMessageContaining("at most 40");
    }

    @Test
    void quantityMustBePositiveAndSensible() {
        assertThat(PackRules.quantity(d("12"))).isEqualTo(d("12.000"));
        assertThat(PackRules.quantity(d("0.5"))).isEqualTo(d("0.500"));
        assertThatThrownBy(() -> PackRules.quantity(d("0"))).hasMessageContaining("more than 0");
        assertThatThrownBy(() -> PackRules.quantity(null)).hasMessageContaining("more than 0");
        assertThatThrownBy(() -> PackRules.quantity(d("1.2345"))).hasMessageContaining("3 decimals");
        assertThatThrownBy(() -> PackRules.quantity(d("1000001"))).hasMessageContaining("too large");
    }

    @Test
    void aPackSellsForItsOwnPriceOrTheUnitPriceTimesTheQuantity() {
        assertThat(PackRules.packPrice(d("10.00"), d("12"), null)).isEqualTo(d("120.00"));
        assertThat(PackRules.packPrice(d("10.00"), d("12"), d("100"))).isEqualTo(d("100.00"));
        assertThat(PackRules.packPrice(null, d("12"), null)).isNull();
        assertThat(PackRules.packPrice(d("0.333"), d("3"), null)).isEqualTo(d("1.00"));
    }

    @Test
    void packsConvertToOwnUnitsAndBackToUnitCost() {
        assertThat(PackRules.units(d("3"), d("12.000"))).isEqualTo(d("36"));
        assertThat(PackRules.unitCost(d("100.00"), d("12.000"))).isEqualTo(d("8.3333"));
        assertThat(PackRules.unitCost(d("120.00"), d("12.000"))).isEqualTo(d("10.0000"));
    }
}
