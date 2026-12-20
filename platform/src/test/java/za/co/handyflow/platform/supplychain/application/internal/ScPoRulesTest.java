package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.supplychain.domain.enums.PoStatus;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ScPoRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void goodLinePasses() {
        assertThat(ScPoRules.lineProblem("Cement", d("10"), d("85.50"), d("15"))).isNull();
        assertThat(ScPoRules.lineProblem("Free sample", d("1"), BigDecimal.ZERO, null)).isNull();
    }
    @Test void negativeAndZeroNumbersAreRefused() {
        assertThat(ScPoRules.lineProblem("X", d("-5"), d("10"), null)).contains("more than zero");
        assertThat(ScPoRules.lineProblem("X", BigDecimal.ZERO, d("10"), null)).contains("more than zero");
        assertThat(ScPoRules.lineProblem("X", d("1"), d("-1"), null)).contains("negative");
        assertThat(ScPoRules.lineProblem("X", null, d("1"), null)).contains("quantity");
        assertThat(ScPoRules.lineProblem("X", d("1"), null, null)).contains("unit cost");
        assertThat(ScPoRules.lineProblem(" ", d("1"), d("1"), null)).contains("description");
        assertThat(ScPoRules.lineProblem("X", d("1"), d("1"), d("101"))).contains("VAT");
        assertThat(ScPoRules.lineProblem("X", d("1.0001"), d("1"), null)).contains("three decimals");
        assertThat(ScPoRules.lineProblem("X", d("1"), d("1.005"), null)).contains("two decimals");
    }
    @Test void cancelWhenNothingHasHappened() {
        assertThat(ScPoRules.cancelProblem(PoStatus.SENT, BigDecimal.ZERO, 0, "Wrong supplier")).isNull();
        assertThat(ScPoRules.cancelProblem(PoStatus.DRAFT, null, 0, "Changed my mind")).isNull();
        assertThat(ScPoRules.cancelProblem(PoStatus.PENDING_APPROVAL, BigDecimal.ZERO, 0, "abc")).isNull();
    }
    @Test void cancelRefusals() {
        assertThat(ScPoRules.cancelProblem(PoStatus.SENT, BigDecimal.ZERO, 0, "  ")).contains("reason");
        assertThat(ScPoRules.cancelProblem(PoStatus.CANCELLED, BigDecimal.ZERO, 0, "again")).contains("already cancelled");
        assertThat(ScPoRules.cancelProblem(PoStatus.FULLY_RECEIVED, d("5"), 0, "oops")).contains("cannot be cancelled");
        assertThat(ScPoRules.cancelProblem(PoStatus.PARTIALLY_RECEIVED, d("2"), 0, "oops")).contains("cannot be cancelled");
        assertThat(ScPoRules.cancelProblem(PoStatus.SENT, d("2"), 0, "oops")).contains("received");
        assertThat(ScPoRules.cancelProblem(PoStatus.SENT, BigDecimal.ZERO, 1, "oops")).contains("invoice");
    }

    @Test void foreignAmountsAreCheckedInRand() {
        assertThat(ScPoRules.inRand(d("9000"), "USD", d("18.5"))).isEqualByComparingTo("166500.00");
        assertThat(ScPoRules.inRand(d("9000"), "ZAR", d("18.5"))).isEqualByComparingTo("9000");
        assertThat(ScPoRules.inRand(d("9000"), null, d("18.5"))).isEqualByComparingTo("9000");
        assertThat(ScPoRules.inRand(d("9000"), "USD", null)).isEqualByComparingTo("9000");
        assertThat(ScPoRules.inRand(d("9000"), "USD", BigDecimal.ZERO)).isEqualByComparingTo("9000");
        assertThat(ScPoRules.inRand(null, "USD", d("18"))).isNull();
    }

    @Test void closingShort() {
        assertThat(ScPoRules.closeShortProblem(PoStatus.PARTIALLY_RECEIVED, d("3"), "Supplier cannot deliver the rest")).isNull();
        assertThat(ScPoRules.closeShortProblem(PoStatus.PARTIALLY_RECEIVED, d("3"), " ")).contains("reason");
        assertThat(ScPoRules.closeShortProblem(PoStatus.SENT, d("3"), "why")).contains("part-received");
        assertThat(ScPoRules.closeShortProblem(PoStatus.FULLY_RECEIVED, d("3"), "why")).contains("part-received");
        assertThat(ScPoRules.closeShortProblem(PoStatus.PARTIALLY_RECEIVED, BigDecimal.ZERO, "why")).contains("Cancel it instead");
    }
}
