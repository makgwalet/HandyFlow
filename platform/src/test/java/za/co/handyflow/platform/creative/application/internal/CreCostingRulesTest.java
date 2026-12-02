package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreCostingRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static CreCostingRules.Entry e(String h, String r) { return new CreCostingRules.Entry(d(h), r == null ? null : d(r)); }

    @Test @DisplayName("time cost is hours times rate, plus other costs; margin is revenue less total")
    void totals() {
        var s = CreCostingRules.summarise(d("10000"), d("6000"), d("20"), List.of(e("10", "300"), e("5.5", "400")), List.of(d("1000"), d("250.50")));
        assertThat(s.timeCost()).isEqualByComparingTo("5200.00");
        assertThat(s.otherCost()).isEqualByComparingTo("1250.50");
        assertThat(s.totalCost()).isEqualByComparingTo("6450.50");
        assertThat(s.margin()).isEqualByComparingTo("3549.50");
        assertThat(s.marginPercent()).isEqualByComparingTo("35.5");
        assertThat(s.loggedHours()).isEqualByComparingTo("15.5");
        assertThat(s.overBudget()).isTrue();
        assertThat(s.remainingBudget()).isEqualByComparingTo("-450.50");
        assertThat(s.budgetUsedPercent()).isEqualByComparingTo("107.5");
    }

    @Test @DisplayName("hours with no rate are counted as hours but not as cost")
    void unrated() {
        var s = CreCostingRules.summarise(null, null, null, List.of(e("4", null), e("2", "100")), List.of());
        assertThat(s.unratedHours()).isEqualByComparingTo("4");
        assertThat(s.loggedHours()).isEqualByComparingTo("6");
        assertThat(s.timeCost()).isEqualByComparingTo("200.00");
    }

    @Test @DisplayName("no quote, no budget: margin and budget figures are null, not zero")
    void missingFigures() {
        var s = CreCostingRules.summarise(null, null, null, List.of(), List.of());
        assertThat(s.margin()).isNull();
        assertThat(s.marginPercent()).isNull();
        assertThat(s.budgetUsedPercent()).isNull();
        assertThat(s.remainingBudget()).isNull();
        assertThat(s.overBudget()).isFalse();
        assertThat(s.totalCost()).isEqualByComparingTo("0");
        assertThat(s.estimatedHours()).isEqualByComparingTo("0");
    }

    @Test @DisplayName("a zero quote or budget gives no percentages (no divide by zero)")
    void zeroBase() {
        var s = CreCostingRules.summarise(d("0"), d("0"), null, List.of(e("1", "100")), List.of());
        assertThat(s.marginPercent()).isNull();
        assertThat(s.budgetUsedPercent()).isNull();
        assertThat(s.overBudget()).isTrue();
    }

    @Test @DisplayName("cost exactly on budget is not over budget")
    void onBudget() {
        var s = CreCostingRules.summarise(null, d("100"), null, List.of(e("1", "100")), List.of());
        assertThat(s.overBudget()).isFalse();
        assertThat(s.budgetUsedPercent()).isEqualByComparingTo("100.0");
    }

    @Test @DisplayName("costing is closed only for cancelled and invoiced jobs")
    void open() {
        assertThat(CreCostingRules.costingOpen("IN_PROGRESS")).isTrue();
        assertThat(CreCostingRules.costingOpen("DELIVERED")).isTrue();
        assertThat(CreCostingRules.costingOpen("CANCELLED")).isFalse();
        assertThat(CreCostingRules.costingOpen("INVOICED")).isFalse();
    }

    @Test @DisplayName("Without the finance permission, hours stay and every rand figure goes")
    void withoutMoney() {
        java.util.UUID id = java.util.UUID.randomUUID();
        var summary = new za.co.handyflow.platform.creative.dto.CostingResponse.Summary(new BigDecimal("5000"), new BigDecimal("4000"), new BigDecimal("6"), new BigDecimal("8"),
                new BigDecimal("1"), new BigDecimal("900"), new BigDecimal("100"), new BigDecimal("1000"), new BigDecimal("4000"), new BigDecimal("80"), null, null, false);
        var time = new za.co.handyflow.platform.creative.dto.CostingResponse.TimeView(id, null, null, java.time.LocalDate.of(2026, 12, 1), new BigDecimal("2"), new BigDecimal("450"),
                new BigDecimal("900"), "layout", null);
        var cost = new za.co.handyflow.platform.creative.dto.CostingResponse.CostView(id, "Stock photos", "Shutterstock", new BigDecimal("100"), java.time.LocalDate.of(2026, 12, 1), null);
        var full = new za.co.handyflow.platform.creative.dto.CostingResponse(new BigDecimal("450"), true, new BigDecimal("500"), summary, List.of(time), List.of(cost), false);

        var r = CreCostingRules.withoutMoney(full);
        assertThat(r.moneyHidden()).isTrue();
        assertThat(r.defaultHourlyRate()).isNull();
        assertThat(r.approvedScopeAmount()).isNull();
        assertThat(r.costs()).isEmpty();
        assertThat(r.summary().revenue()).isNull();
        assertThat(r.summary().totalCost()).isNull();
        assertThat(r.summary().margin()).isNull();
        assertThat(r.summary().loggedHours()).isEqualByComparingTo("6");
        assertThat(r.summary().unratedHours()).isEqualByComparingTo("1");
        assertThat(r.time()).hasSize(1);
        assertThat(r.time().get(0).hours()).isEqualByComparingTo("2");
        assertThat(r.time().get(0).hourlyRate()).isNull();
        assertThat(r.time().get(0).cost()).isNull();
        assertThat(r.time().get(0).description()).isEqualTo("layout");
    }
}
