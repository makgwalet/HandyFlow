package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.application.internal.FuelVatRules.Treatment;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** Fuel audit P0-2: VAT treatment per fuel product. */
class FuelVatRulesTest {

    static final BigDecimal STD = new BigDecimal("15");

    @Test
    void petrolAndDieselInEveryGradeAreZeroRatedFuelLevyGoods() {
        for (String f : new String[] {"DIESEL", "diesel", "DIESEL_50PPM", "DIESEL_500PPM", "PETROL", "PETROL_95", "PETROL_93", "ULP_95", "LRP", "BIODIESEL"}) {
            assertThat(FuelVatRules.treatmentOf(f)).as(f).isEqualTo(Treatment.ZERO_FUEL_LEVY);
            assertThat(FuelVatRules.rateFor(f, STD)).as(f).isEqualByComparingTo("0");
        }
    }

    @Test
    void paraffinIsZeroRatedAndTheLineSaysMarked() {
        assertThat(FuelVatRules.treatmentOf("PARAFFIN")).isEqualTo(Treatment.ZERO_MARKED_PARAFFIN);
        assertThat(FuelVatRules.rateFor("PARAFFIN", STD)).isEqualByComparingTo("0");
        assertThat(FuelVatRules.productLabel("PARAFFIN")).startsWith("Marked illuminating paraffin");
    }

    @Test
    void gasLubricantsAndUnknownProductsAreStandardRated() {
        for (String f : new String[] {"GAS", "LPG", "OTHER", "LUBRICANTS", "ADBLUE", "JET_A1", "", null}) {
            assertThat(FuelVatRules.treatmentOf(f)).as(String.valueOf(f)).isEqualTo(Treatment.STANDARD);
            assertThat(FuelVatRules.rateFor(f, STD)).as(String.valueOf(f)).isEqualByComparingTo("15");
        }
    }

    @Test
    void notRegisteredMeansNoVatOnAnything() {
        assertThat(FuelVatRules.rateFor("GAS", BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThat(FuelVatRules.rateFor("GAS", null)).isEqualByComparingTo("0");
    }

    @Test
    void dieselLineNamesTheZeroRating() {
        assertThat(FuelVatRules.productLabel("DIESEL_50PPM")).isEqualTo("DIESEL 50PPM (zero-rated, s11(1)(h))");
        assertThat(FuelVatRules.productLabel("GAS")).isEqualTo("GAS");
    }

    @Test
    void unmarkedParaffinIsStandardRatedAndPlainParaffinStaysMarked() {
        assertThat(FuelVatRules.treatmentOf("PARAFFIN_UNMARKED")).isEqualTo(Treatment.STANDARD_UNMARKED_PARAFFIN);
        assertThat(FuelVatRules.treatmentOf("paraffin unmarked")).isEqualTo(Treatment.STANDARD_UNMARKED_PARAFFIN);
        assertThat(FuelVatRules.rateFor("PARAFFIN_UNMARKED", STD)).isEqualByComparingTo(STD);
        assertThat(FuelVatRules.productLabel("PARAFFIN_UNMARKED")).startsWith("Unmarked illuminating paraffin");
        assertThat(FuelVatRules.treatmentOf("PARAFFIN")).isEqualTo(Treatment.ZERO_MARKED_PARAFFIN);
    }
}
