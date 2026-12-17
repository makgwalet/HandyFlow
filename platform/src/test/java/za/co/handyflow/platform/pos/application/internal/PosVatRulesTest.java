package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosVatRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void aBusinessThatIsNotRegisteredChargesNoVatOnAnyLine() {
        for (var c : PosVatRules.ItemClass.values())
            assertThat(PosVatRules.rate(false, d("15.00"), c)).isEqualByComparingTo("0");
    }

    @Test void aRegisteredBusinessChargesTheCompanyRateOnStandardItemsOnly() {
        assertThat(PosVatRules.rate(true, d("15.00"), PosVatRules.ItemClass.STANDARD)).isEqualByComparingTo("15.00");
        assertThat(PosVatRules.rate(true, d("16.00"), PosVatRules.ItemClass.STANDARD)).isEqualByComparingTo("16.00");   // follows the company, not the item
        assertThat(PosVatRules.rate(true, d("15.00"), PosVatRules.ItemClass.ZERO_RATED)).isEqualByComparingTo("0");
        assertThat(PosVatRules.rate(true, d("15.00"), PosVatRules.ItemClass.EXEMPT)).isEqualByComparingTo("0");
    }

    @Test void theClassIsReadTheWayTheCatalogueReadsIt() {
        assertThat(PosVatRules.classOf(d("15.00"), false)).isEqualTo(PosVatRules.ItemClass.STANDARD);
        assertThat(PosVatRules.classOf(d("14.00"), false)).isEqualTo(PosVatRules.ItemClass.STANDARD);   // an old rate is still standard
        assertThat(PosVatRules.classOf(d("0"), false)).isEqualTo(PosVatRules.ItemClass.ZERO_RATED);
        assertThat(PosVatRules.classOf(d("15.00"), true)).isEqualTo(PosVatRules.ItemClass.EXEMPT);
        assertThat(PosVatRules.classOf(null, false)).isEqualTo(PosVatRules.ItemClass.STANDARD);
    }

    @Test void aMissingCompanyRateChargesNothingRatherThanGuessing() {
        assertThat(PosVatRules.rate(true, null, PosVatRules.ItemClass.STANDARD)).isEqualByComparingTo("0");
    }

    @Test void aCustomItemIsStandardUnlessTheCashierChoosesOtherwise() {
        assertThat(PosVatRules.customClass(null)).isEqualTo(PosVatRules.ItemClass.STANDARD);
        assertThat(PosVatRules.customClass("  ")).isEqualTo(PosVatRules.ItemClass.STANDARD);
        assertThat(PosVatRules.customClass("standard")).isEqualTo(PosVatRules.ItemClass.STANDARD);
        assertThat(PosVatRules.customClass("zero-rated")).isEqualTo(PosVatRules.ItemClass.ZERO_RATED);
        assertThat(PosVatRules.customClass("Zero rated")).isEqualTo(PosVatRules.ItemClass.ZERO_RATED);
        assertThat(PosVatRules.customClass("EXEMPT")).isEqualTo(PosVatRules.ItemClass.EXEMPT);
    }

    @Test void anUnknownClassIsRefusedNotGuessed() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> PosVatRules.customClass("reduced"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("zero-rated");
    }
}
