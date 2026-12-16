package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosSalesByRules.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosSalesByRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void refundsComeOffAndARefundOnlyGroupIsStillShown() {
        List<Group> g = PosSalesByRules.merge(
                List.of(new Row("T1", "Front", 3, d("300.00"), d("39.13")), new Row("T2", "Back", 1, d("50.00"), d("6.52"))),
                List.of(new Row("T1", "Front", 1, d("100.00"), d("13.04")), new Row("T3", "Gone", 1, d("20.00"), d("2.61"))));
        assertThat(g).extracting(Group::key).containsExactly("T1", "T2", "T3");
        assertThat(g.get(0).netTotal()).isEqualByComparingTo("200");
        assertThat(g.get(0).netVat()).isEqualByComparingTo("26.09");
        assertThat(g.get(2).netTotal()).isEqualByComparingTo("-20");
        assertThat(g.get(2).salesCount()).isZero();
        Group t = PosSalesByRules.totals(g);
        assertThat(t.netTotal()).isEqualByComparingTo("230");
        assertThat(t.salesCount()).isEqualTo(4);
        assertThat(t.refundCount()).isEqualTo(2);
    }

    @Test void rowsWithTheSameKeyAddUpAndNullVatCountsAsZero() {
        List<Group> g = PosSalesByRules.merge(List.of(new Row("x", "X", 1, d("10"), d("1")), new Row("x", "X", 2, d("5"), null)), List.of());
        assertThat(g).hasSize(1);
        assertThat(g.get(0).salesCount()).isEqualTo(3);
        assertThat(g.get(0).salesTotal()).isEqualByComparingTo("15");
    }

    @Test void emptyInEmptyOut() { assertThat(PosSalesByRules.merge(List.of(), List.of())).isEmpty(); }

    @Test void resultsAreCapped() {
        List<Row> many = new ArrayList<>();
        for (int i = 0; i < 600; i++) many.add(new Row("k" + i, "L" + i, 1, d("1"), d("0")));
        assertThat(PosSalesByRules.merge(many, List.of())).hasSize(PosSalesByRules.MAX_GROUPS);
    }

    @Test void theDateRangeIsBounded() {
        PosSalesByRules.checkRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31));   // 365 days
        PosSalesByRules.checkRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 1));
        assertThatThrownBy(() -> PosSalesByRules.checkRange(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosSalesByRules.checkRange(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosSalesByRules.checkRange(null, LocalDate.of(2026, 1, 1))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void groupByParsesTillAndCashierOnly() {
        assertThat(PosSalesByRules.GroupBy.parse(" till ")).isEqualTo(PosSalesByRules.GroupBy.TILL);
        assertThat(PosSalesByRules.GroupBy.parse("Cashier")).isEqualTo(PosSalesByRules.GroupBy.CASHIER);
        assertThatThrownBy(() -> PosSalesByRules.GroupBy.parse("HOUR")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PosSalesByRules.GroupBy.parse(null)).isInstanceOf(IllegalArgumentException.class);
    }
}
