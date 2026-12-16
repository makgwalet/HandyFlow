package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosMarginRules.Group;
import za.co.handyflow.platform.pos.application.internal.PosMarginRules.Row;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosMarginRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static Group find(List<Group> g, String key) { return g.stream().filter(x -> x.key().equals(key)).findFirst().orElseThrow(); }

    private final List<Group> groups = PosMarginRules.merge(
            List.of(new Row("A", "Alpha", d("10"), d("1000"), d("1000"), d("600")),
                    new Row("B", "Beta", d("5"), d("500"), d("0"), d("0")),
                    new Row("C", "Cee", d("4"), d("400"), d("100"), d("80"))),
            List.of(new Row("A", "Alpha", d("2"), d("200"), d("200"), d("120"))));

    @Test void returnsTakeBothTheRevenueAndTheCostBack() {
        Group a = find(groups, "A");
        assertThat(a.qty()).isEqualByComparingTo("8");
        assertThat(a.revenue()).isEqualByComparingTo("800");
        assertThat(a.cost()).isEqualByComparingTo("480");
        assertThat(a.margin()).isEqualByComparingTo("320");
        assertThat(a.marginPct()).isEqualByComparingTo("40.0");
    }

    @Test void anItemWithNoKnownCostHasNoMarginAndIsNeverShownAsFullMargin() {
        Group b = find(groups, "B");
        assertThat(b.marginPct()).isNull();
        assertThat(b.margin()).isEqualByComparingTo("0");
        assertThat(b.unknownCostRevenue()).isEqualByComparingTo("500");
    }

    @Test void aPartlyCostedItemWorksMarginOutOnTheCostedPartOnly() {
        Group c = find(groups, "C");
        assertThat(c.unknownCostRevenue()).isEqualByComparingTo("300");
        assertThat(c.margin()).isEqualByComparingTo("20");
        assertThat(c.marginPct()).isEqualByComparingTo("20.0");
    }

    @Test void biggestMarginComesFirstAndTotalsAddUp() {
        assertThat(groups.get(0).key()).isEqualTo("A");
        Group t = PosMarginRules.totals(groups);
        assertThat(t.revenue()).isEqualByComparingTo("1700");
        assertThat(t.margin()).isEqualByComparingTo("340");
        assertThat(t.unknownCostRevenue()).isEqualByComparingTo("800");
        assertThat(t.marginPct()).isEqualByComparingTo("37.8");
    }

    @Test void anItemOnlyReturnedInThePeriodIsStillShown() {
        List<Group> r = PosMarginRules.merge(List.of(), List.of(new Row("Z", "Zed", d("1"), d("50"), d("50"), d("30"))));
        assertThat(r).hasSize(1);
        assertThat(r.get(0).margin()).isEqualByComparingTo("-20");
    }

    @Test void rowsWithTheSameKeyAddAndNullsCountAsZero() {
        List<Group> m = PosMarginRules.merge(List.of(new Row("x", "X", d("1"), d("10"), d("10"), d("4")),
                new Row("x", "X", d("1"), d("10"), null, null)), List.of());
        assertThat(m).hasSize(1);
        assertThat(m.get(0).revenue()).isEqualByComparingTo("20");
        assertThat(m.get(0).margin()).isEqualByComparingTo("6");
    }

    @Test void resultsAreCapped() {
        List<Row> many = new ArrayList<>();
        for (int i = 0; i < 600; i++) many.add(new Row("k" + i, "L" + i, d("1"), d("1"), d("1"), d("0.5")));
        assertThat(PosMarginRules.merge(many, List.of())).hasSize(PosMarginRules.MAX_GROUPS);
    }

    @Test void aCostOfZeroOrLessMeansNotSetNotFree() {
        assertThat(PosMarginRules.usableCost(d("0"))).isNull();
        assertThat(PosMarginRules.usableCost(null)).isNull();
        assertThat(PosMarginRules.usableCost(d("-1"))).isNull();
        assertThat(PosMarginRules.usableCost(d("12.5"))).isEqualByComparingTo("12.5");
    }
}
