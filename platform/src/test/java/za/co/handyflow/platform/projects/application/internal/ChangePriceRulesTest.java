package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class ChangePriceRulesTest {
    static BigDecimal n(String s) { return new BigDecimal(s); }

    @Test
    void suggestsCostPlusMarkup() {
        assertEquals(n("11500.00"), ChangePriceRules.suggest(n("10000"), n("15")));
        assertEquals(n("1123.50"), ChangePriceRules.suggest(n("1000"), n("12.35")));
    }

    @Test
    void noMarkupOrAReductionPricesAtCost() {
        assertEquals(n("10000.00"), ChangePriceRules.suggest(n("10000"), null));
        assertEquals(n("10000.00"), ChangePriceRules.suggest(n("10000"), BigDecimal.ZERO));
        assertEquals(n("-2000.00"), ChangePriceRules.suggest(n("-2000"), n("15")));
        assertEquals(n("0.00"), ChangePriceRules.suggest(null, n("15")));
    }

    @Test
    void aTypedPriceWinsOverTheSuggestion() {
        assertEquals(n("9000.00"), ChangePriceRules.choose(n("9000"), n("10000"), n("15")));
        assertEquals(n("11500.00"), ChangePriceRules.choose(null, n("10000"), n("15")));
    }

    @Test
    void oldChangeOrdersAreStillPricedAtCost() {
        assertEquals(n("750"), ChangePriceRules.effective(null, n("750")));
        assertEquals(n("900"), ChangePriceRules.effective(n("900"), n("750")));
    }

    @Test
    void contractValueMovesByThePriceNotTheCost() {
        assertEquals(n("1115000"), ChangePriceRules.newContractValue(n("1000000"), n("115000")));
        assertEquals(n("998000"), ChangePriceRules.newContractValue(n("1000000"), n("-2000")));
        assertNull(ChangePriceRules.newContractValue(null, n("115000")));
    }
}
