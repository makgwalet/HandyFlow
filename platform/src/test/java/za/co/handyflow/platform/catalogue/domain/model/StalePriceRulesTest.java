package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class StalePriceRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void anUnchangedPriceIsSafeToApplyOver() {
        assertThat(PricingRules.stalePriceProblem(d("100.00"), d("100"))).isNull();
    }

    @Test
    void anEditedPriceIsNotOverwrittenAndTheMessageSaysWhy() {
        String p = PricingRules.stalePriceProblem(d("100.00"), d("110.00"));
        assertThat(p).contains("R 100.00").contains("R 110.00").contains("Propose it again");
    }

    @Test
    void anUnknownPriceIsNotBlocked() {
        assertThat(PricingRules.stalePriceProblem(null, d("110.00"))).isNull();
        assertThat(PricingRules.stalePriceProblem(d("100.00"), null)).isNull();
    }
}
