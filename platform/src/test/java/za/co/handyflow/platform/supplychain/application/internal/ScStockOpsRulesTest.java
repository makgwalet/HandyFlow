package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ScStockOpsRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void transferOk() { assertThat(ScStockOpsRules.transferProblem(A, B, d("5"), d("10"), d("2"), "Site needs it")).isNull(); }
    @Test void transferRefusals() {
        assertThat(ScStockOpsRules.transferProblem(A, A, d("1"), d("10"), d("0"), "why")).contains("already at");
        assertThat(ScStockOpsRules.transferProblem(null, B, d("1"), d("10"), d("0"), "why")).contains("Choose");
        assertThat(ScStockOpsRules.transferProblem(A, B, d("0"), d("10"), d("0"), "why")).contains("more than zero");
        assertThat(ScStockOpsRules.transferProblem(A, B, d("1"), d("10"), d("0"), " ")).contains("reason");
        assertThat(ScStockOpsRules.transferProblem(A, B, d("9"), d("10"), d("2"), "why")).contains("Only 8 is available");
        assertThat(ScStockOpsRules.transferProblem(A, B, d("1.0001"), d("10"), d("0"), "why")).contains("three decimals");
    }
    @Test void adjustments() {
        assertThat(ScStockOpsRules.adjustmentProblem("UP", d("3"), d("0"), "Found in the yard")).isNull();
        assertThat(ScStockOpsRules.adjustmentProblem("DOWN", d("3"), d("3"), "Damaged")).isNull();
        assertThat(ScStockOpsRules.adjustmentProblem("DOWN", d("4"), d("3"), "Damaged")).contains("Only 3 is on hand");
        assertThat(ScStockOpsRules.adjustmentProblem("WASTE", d("1"), d("0"), "Expired")).contains("Only 0 is on hand");
        assertThat(ScStockOpsRules.adjustmentProblem("SIDEWAYS", d("1"), d("5"), "x y z")).contains("Choose");
        assertThat(ScStockOpsRules.adjustmentProblem("UP", d("1"), d("5"), "")).contains("reason");
    }
    @Test void ledgerTypesAndSigns() {
        assertThat(ScStockOpsRules.movementType("UP")).isEqualTo("ADJUSTMENT_UP");
        assertThat(ScStockOpsRules.movementType("DOWN")).isEqualTo("ADJUSTMENT_DOWN");
        assertThat(ScStockOpsRules.movementType("WASTE")).isEqualTo("WASTE");
        assertThat(ScStockOpsRules.signed("UP", d("2"))).isEqualByComparingTo("2");
        assertThat(ScStockOpsRules.signed("WASTE", d("2"))).isEqualByComparingTo("-2");
    }
}
