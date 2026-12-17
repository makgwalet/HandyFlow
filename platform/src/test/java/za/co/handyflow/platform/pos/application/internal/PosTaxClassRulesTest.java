package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosTaxClassRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static PosTaxClassRules.Row row(String c, String net, String vat, String gross) { return new PosTaxClassRules.Row(c, d(net), d(vat), d(gross)); }

    @Test void salesLessRefundsPerClassInAFixedOrder() {
        var r = PosTaxClassRules.merge(
                List.of(row("EXEMPT", "50.00", "0", "50.00"), row("STANDARD", "200.00", "30.00", "230.00"), row("ZERO_RATED", "10.00", "0", "10.00")),
                List.of(row("STANDARD", "100.00", "15.00", "115.00")));
        assertThat(r.lines()).extracting(PosTaxClassRules.Line::taxClass).containsExactly("STANDARD", "ZERO_RATED", "EXEMPT");
        assertThat(r.lines().get(0).net()).isEqualByComparingTo("100.00");
        assertThat(r.lines().get(0).vat()).isEqualByComparingTo("15.00");
        assertThat(r.total().gross()).isEqualByComparingTo("175.00");
    }

    @Test void aLineWithNoRecordedClassIsItsOwnRowAndNeverMergedIntoAnother() {
        var r = PosTaxClassRules.merge(List.of(row(null, "100.00", "15.00", "115.00"), row("STANDARD", "10.00", "1.50", "11.50")), List.of());
        assertThat(r.lines()).extracting(PosTaxClassRules.Line::taxClass).containsExactly("STANDARD", "NOT_RECORDED");
        assertThat(r.lines().get(1).gross()).isEqualByComparingTo("115.00");
    }

    @Test void classesWithNothingAreLeftOutAndAnEmptyPeriodIsAZeroTotal() {
        var r = PosTaxClassRules.merge(List.of(), List.of());
        assertThat(r.lines()).isEmpty();
        assertThat(r.total().gross()).isEqualByComparingTo("0");
    }

    @Test void aRefundWithNoSaleInThePeriodShowsNegative() {
        var r = PosTaxClassRules.merge(List.of(), List.of(row("STANDARD", "10.00", "1.50", "11.50")));
        assertThat(r.lines().get(0).gross()).isEqualByComparingTo("-11.50");
    }
}
