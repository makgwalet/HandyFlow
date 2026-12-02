package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreFreelancerRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test @DisplayName("a rand freelancer needs no exchange rate; a foreign one must have it")
    void exchangeRateRequiredForForeign() {
        assertThat(CreFreelancerRules.problem("Thandi", "HOURLY", d("450"), "ZAR", null)).isNull();
        assertThat(CreFreelancerRules.problem("Sam", "DAILY", d("300"), "USD", null)).contains("exchange rate");
        assertThat(CreFreelancerRules.problem("Sam", "DAILY", d("300"), "USD", BigDecimal.ZERO)).contains("exchange rate");
        assertThat(CreFreelancerRules.problem("Sam", "DAILY", d("300"), "USD", d("18.50"))).isNull();
    }

    @Test @DisplayName("name, rate type, rate and currency are checked")
    void validation() {
        assertThat(CreFreelancerRules.problem(" ", "HOURLY", d("1"), "ZAR", null)).contains("name");
        assertThat(CreFreelancerRules.problem("A", "WEEKLY", d("1"), "ZAR", null)).contains("HOURLY or DAILY");
        assertThat(CreFreelancerRules.problem("A", "HOURLY", d("-1"), "ZAR", null)).contains("zero or more");
        assertThat(CreFreelancerRules.problem("A", "HOURLY", d("1"), "rand", null)).contains("three-letter");
    }

    @Test @DisplayName("cost is units times rate times exchange rate, in rand to the cent")
    void cost() {
        assertThat(CreFreelancerRules.cost(d("8"), d("450"), BigDecimal.ONE)).isEqualByComparingTo("3600.00");
        assertThat(CreFreelancerRules.cost(d("2"), d("300"), d("18.5"))).isEqualByComparingTo("11100.00");
        assertThat(CreFreelancerRules.exchange("ZAR", d("5"))).isEqualByComparingTo("1");
        assertThat(CreFreelancerRules.exchange("USD", d("18.5"))).isEqualByComparingTo("18.5");
    }

    @Test @DisplayName("one entry is at most 24 hours or 1 day")
    void unitLimits() {
        assertThat(CreFreelancerRules.unitsProblem("HOURLY", d("8"))).isNull();
        assertThat(CreFreelancerRules.unitsProblem("HOURLY", d("25"))).contains("at most 24");
        assertThat(CreFreelancerRules.unitsProblem("DAILY", d("0.5"))).isNull();
        assertThat(CreFreelancerRules.unitsProblem("DAILY", d("2"))).contains("at most 1");
        assertThat(CreFreelancerRules.unitsProblem("DAILY", BigDecimal.ZERO)).contains("days");
    }

    @Test @DisplayName("only approved entries are cost; pending ones are shown apart; billable and non-billable are split")
    void totals() {
        var t = CreFreelancerRules.totals(List.of(
                new CreFreelancerRules.Line(d("10"), true, true, d("500"), BigDecimal.ONE),
                new CreFreelancerRules.Line(d("4"), false, true, d("500"), BigDecimal.ONE),
                new CreFreelancerRules.Line(d("6"), true, false, d("600"), BigDecimal.ONE)));

        assertThat(t.approvedUnits()).isEqualByComparingTo("14");
        assertThat(t.approvedCost()).isEqualByComparingTo("7000");
        assertThat(t.pendingUnits()).isEqualByComparingTo("6");
        assertThat(t.pendingCost()).isEqualByComparingTo("3600");
        assertThat(t.billableUnits()).isEqualByComparingTo("16");
        assertThat(t.nonBillableUnits()).isEqualByComparingTo("4");
    }

    @Test @DisplayName("an approved entry keeps the rate it was approved at")
    void approvedRateFixed() {
        var t = CreFreelancerRules.totals(List.of(new CreFreelancerRules.Line(d("2"), true, true, d("400"), BigDecimal.ONE)));
        assertThat(t.approvedCost()).isEqualByComparingTo("800");
    }
}
