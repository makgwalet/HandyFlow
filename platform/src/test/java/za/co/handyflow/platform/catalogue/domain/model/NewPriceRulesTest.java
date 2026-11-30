package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class NewPriceRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aHeldPersonMayOnlyEnterZeroOnANewItem() {
        NewPriceRules.checkNewItem(true, false, d("0.00"));
        assertThatThrownBy(() -> NewPriceRules.checkNewItem(true, false, d("80.00"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPriceManagerOrAnAccountWithoutApprovalIsNotHeld() {
        NewPriceRules.checkNewItem(true, true, d("80.00"));
        NewPriceRules.checkNewItem(false, false, d("80.00"));
        assertThat(NewPriceRules.held(true, true)).isFalse();
        assertThat(NewPriceRules.held(false, false)).isFalse();
        assertThat(NewPriceRules.held(true, false)).isTrue();
    }

    @Test
    void aHeldPersonsVariantMayOnlyUseTheMainItemsPrice() {
        NewPriceRules.checkNewVariant(true, false, null, d("95.00"));
        NewPriceRules.checkNewVariant(true, false, d("95.0"), d("95.00"));
        assertThatThrownBy(() -> NewPriceRules.checkNewVariant(true, false, d("80.00"), d("95.00"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NewPriceRules.checkNewVariant(true, false, d("0.00"), d("95.00"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NewPriceRules.checkNewVariant(true, false, d("80.00"), null)).isInstanceOf(IllegalArgumentException.class);
        NewPriceRules.checkNewVariant(true, true, d("80.00"), d("95.00"));
    }

    @Test
    void aHeldPersonCannotMakeAnItemLiveWhileItsPriceIsZero() {
        assertThatThrownBy(() -> NewPriceRules.checkActivation(true, false, d("0.00"))).isInstanceOf(IllegalArgumentException.class);
        NewPriceRules.checkActivation(true, false, d("120.00"));
        NewPriceRules.checkActivation(true, true, d("0.00"));
        NewPriceRules.checkActivation(false, false, d("0.00"));
    }
}
