package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosLedgerRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void aNormalSessionPostsSalesAsBefore() {
        PosLedgerRules.Plan p = PosLedgerRules.plan(d("230.00"), d("30.00"), false);
        assertThat(p.reversed()).isFalse();
        assertThat(p.total()).isEqualByComparingTo("230.00");
        assertThat(p.revenue()).isEqualByComparingTo("200.00");
        assertThat(p.vat()).isEqualByComparingTo("30.00");
    }

    @Test void nothingIsPostedForNoSalesOrWhenNettingIsOffAndTheTotalIsNegative() {
        assertThat(PosLedgerRules.plan(BigDecimal.ZERO, BigDecimal.ZERO, false)).isNull();
        assertThat(PosLedgerRules.plan(null, null, true)).isNull();
        assertThat(PosLedgerRules.plan(d("-10"), d("-1.30"), false)).isNull();
    }

    @Test void whenRefundsExceedSalesTheDifferenceIsPostedTheOtherWay() {
        PosLedgerRules.Plan p = PosLedgerRules.plan(d("-115.00"), d("-15.00"), true);
        assertThat(p.reversed()).isTrue();
        assertThat(p.total()).isEqualByComparingTo("115.00");
        assertThat(p.revenue()).isEqualByComparingTo("100.00");
        assertThat(p.vat()).isEqualByComparingTo("15.00");
    }

    @Test void noVatMeansNoVatLine() {
        assertThat(PosLedgerRules.plan(d("50"), null, false).vat()).isEqualByComparingTo("0");
    }

    @Test void vatNeverExceedsTheTotal() {
        PosLedgerRules.Plan p = PosLedgerRules.plan(d("10"), d("12"), false);
        assertThat(p.vat()).isEqualByComparingTo("10");
        assertThat(p.revenue()).isEqualByComparingTo("0");
    }
}
