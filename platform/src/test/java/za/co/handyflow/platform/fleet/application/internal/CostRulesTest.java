package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.CostRules.Span;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CostRulesTest {

    private static LocalDate d(String s) { return LocalDate.parse(s); }

    @Test
    void wholePolicyInsidePeriodCountsInFull() {
        // 2026 is not a leap year: 365 days
        BigDecimal part = CostRules.prorate(new BigDecimal("36500.00"), d("2026-01-01"), d("2026-12-31"),
                d("2026-01-01"), d("2026-12-31"));
        assertThat(part).isEqualByComparingTo("36500.00");
    }

    @Test
    void oneMonthOfAYearPolicyIsItsShareOfDays() {
        // 30 of 365 days
        BigDecimal part = CostRules.prorate(new BigDecimal("36500.00"), d("2026-01-01"), d("2026-12-31"),
                d("2026-06-01"), d("2026-06-30"));
        assertThat(part).isEqualByComparingTo("3000.00");
    }

    @Test
    void policyOutsideThePeriodCountsNothing() {
        assertThat(CostRules.prorate(new BigDecimal("1000"), d("2025-01-01"), d("2025-12-31"),
                d("2026-06-01"), d("2026-06-30"))).isEqualByComparingTo("0");
    }

    @Test
    void policyStartingMidPeriodCountsOnlyItsDays() {
        // 10 days of a 10-day policy, all inside the period
        assertThat(CostRules.prorate(new BigDecimal("500"), d("2026-06-21"), d("2026-06-30"),
                d("2026-06-01"), d("2026-06-30"))).isEqualByComparingTo("500.00");
        // period ends halfway through the policy: 5 of 10 days
        assertThat(CostRules.prorate(new BigDecimal("500"), d("2026-06-21"), d("2026-06-30"),
                d("2026-06-01"), d("2026-06-25"))).isEqualByComparingTo("250.00");
    }

    @Test
    void missingPremiumOrBadDatesCountNothing() {
        assertThat(CostRules.prorate(null, d("2026-01-01"), d("2026-12-31"), d("2026-06-01"), d("2026-06-30")))
                .isEqualByComparingTo("0");
        assertThat(CostRules.prorate(new BigDecimal("100"), d("2026-12-31"), d("2026-01-01"),
                d("2026-06-01"), d("2026-06-30"))).isEqualByComparingTo("0");
    }

    @Test
    void retreadBelongsToTheVehicleTheTyreWasLastOn() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        List<Span> spans = List.of(new Span(a, d("2026-01-10")), new Span(b, d("2026-04-01")));
        assertThat(CostRules.vehicleForDate(spans, d("2026-03-15"))).isEqualTo(a);
        assertThat(CostRules.vehicleForDate(spans, d("2026-05-02"))).isEqualTo(b);
    }

    @Test
    void retreadOfATyreNeverFittedHasNoVehicle() {
        assertThat(CostRules.vehicleForDate(List.of(new Span(UUID.randomUUID(), d("2026-04-01"))), d("2026-03-01"))).isNull();
        assertThat(CostRules.vehicleForDate(List.of(), d("2026-03-01"))).isNull();
    }
}
