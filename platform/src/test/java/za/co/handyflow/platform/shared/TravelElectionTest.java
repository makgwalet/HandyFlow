package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.TravelElectionRules;
import za.co.handyflow.platform.shared.StatutoryYearRules.Bracket;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A person's own taxable share of the travel allowance (audit 3.3). Worked by hand: R30 000 pay, R4 000 travel. */
class TravelElectionTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final StatutoryYearRules Y2027 = new StatutoryYearRules(2027,
            LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
            List.of(new Bracket(d("0"), d("245100"), d("0"), d("18")),
                    new Bracket(d("245100"), null, d("44118"), d("26"))),
            d("17820"), d("9765"), d("3249"), d("376"), d("376"), d("254"),
            d("17712"), d("0.01"), d("0.01"), d("0.01"), d("500000"), d("430000"), d("0.275"), d("0.8"));

    private static final SarsPayeCalculator.Inputs IN = new SarsPayeCalculator.Inputs(d("30000"), d("4000"), null, null,
            LocalDate.of(1990, 6, 1), 0, d("1000000"), d("5000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

    @Test
    void noOwnShareLeavesTheYearUntouched() {
        assertThat(Y2027.withTravelTaxablePct(null) == Y2027).isTrue();
        assertThat(Y2027.withTravelTaxablePct(null).travelTaxablePct().compareTo(d("0.8")) == 0).isTrue();
    }

    @Test
    void anOwnShareChangesOnlyTheTravelShare() {
        StatutoryYearRules own = Y2027.withTravelTaxablePct(d("0.5"));
        assertThat(own.travelTaxablePct().compareTo(d("0.5")) == 0).isTrue();
        assertThat(own.taxYear() == 2027 && own.sdlRate().compareTo(Y2027.sdlRate()) == 0 && own.uifMonthlyCeiling().compareTo(Y2027.uifMonthlyCeiling()) == 0).isTrue();
        assertThat(own.brackets().equals(Y2027.brackets()) && own.primaryRebate().compareTo(Y2027.primaryRebate()) == 0).isTrue();
        assertThat(own.effectiveFrom().equals(Y2027.effectiveFrom()) && own.effectiveTo().equals(Y2027.effectiveTo())).isTrue();
        assertThat(own.retirementCapPct().compareTo(Y2027.retirementCapPct()) == 0 && own.mtcTaxpayer().compareTo(Y2027.mtcTaxpayer()) == 0).isTrue();
    }

    @Test
    void aLowerShareMeansLessTaxableIncomeAndLessPaye() {
        SarsPayrollResult year = SarsPayeCalculator.calculate(IN, Y2027, 12, null, false);
        SarsPayrollResult own = SarsPayeCalculator.calculate(IN, Y2027.withTravelTaxablePct(d("0.5")), 12, null, false);
        // 4 000 x 80% x 12 = 38 400 against 4 000 x 50% x 12 = 24 000 of annual taxable travel
        assertThat(year.taxableIncome().subtract(own.taxableIncome()).compareTo(d("14400")) == 0).isTrue();
        assertThat(own.payeAmount().compareTo(year.payeAmount()) < 0).isTrue();
    }

    @Test
    void theSameShareAsTheYearGivesTheSameFigures() {
        SarsPayrollResult year = SarsPayeCalculator.calculate(IN, Y2027, 12, null, false);
        SarsPayrollResult same = SarsPayeCalculator.calculate(IN, Y2027.withTravelTaxablePct(d("0.8")), 12, null, false);
        assertThat(same.payeAmount().compareTo(year.payeAmount()) == 0 && same.taxableIncome().compareTo(year.taxableIncome()) == 0).isTrue();
    }

    @Test
    void theWideSdlBaseFollowsTheOwnShare() {
        // 30 000 + 4 000 x 50% + 5 000 = 37 000 -> SDL 370 (the year's 80% share would give 38 200 -> 382)
        SarsPayrollResult own = SarsPayeCalculator.calculate(IN, Y2027.withTravelTaxablePct(d("0.5")), 12, null, true);
        assertThat(own.sdlAmount().compareTo(d("370.00")) == 0).isTrue();
    }

    @Test
    void percentRulesAcceptBlankAndRefuseTheOutOfRange() {
        assertThat(TravelElectionRules.percentProblem(null) == null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("55")) == null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("100")) == null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("0.01")) == null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("0")) != null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("-1")) != null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("100.01")) != null).isTrue();
        assertThat(TravelElectionRules.percentProblem(d("55.555")) != null).isTrue();
    }

    @Test
    void percentAndFractionRoundTrip() {
        assertThat(TravelElectionRules.toFraction(d("55")).compareTo(d("0.55")) == 0).isTrue();
        assertThat(TravelElectionRules.toFraction(d("33.33")).compareTo(d("0.3333")) == 0).isTrue();
        assertThat(TravelElectionRules.toFraction(null) == null).isTrue();
        assertThat(TravelElectionRules.toPercent(d("0.5500")).compareTo(d("55")) == 0).isTrue();
        assertThat(TravelElectionRules.toPercent(null) == null).isTrue();
        assertThat(TravelElectionRules.resolve(d("0.5"), d("0.8")).compareTo(d("0.5")) == 0).isTrue();
        assertThat(TravelElectionRules.resolve(null, d("0.8")).compareTo(d("0.8")) == 0).isTrue();
    }

    @Test
    void aReasonIsNeeded() {
        assertThat(TravelElectionRules.reasonProblem(null) != null && TravelElectionRules.reasonProblem(" ab ") != null).isTrue();
        assertThat(TravelElectionRules.reasonProblem("agreed with the employee") == null).isTrue();
    }
}
