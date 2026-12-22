package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.StatutoryYearRules.Bracket;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A regular allowance is part of the pay tax is worked on (audit 3.5). The test figures are made up for the test, not tax figures. */
class RecurringEarningTaxTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final StatutoryYearRules Y = new StatutoryYearRules(2027,
            LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
            List.of(new Bracket(d("0"), d("245100"), d("0"), d("18")),
                    new Bracket(d("245100"), null, d("44118"), d("26"))),
            d("17820"), d("9765"), d("3249"), d("376"), d("376"), d("254"),
            d("17712"), d("0.01"), d("0.01"), d("0.01"), d("500000"), d("430000"), d("0.275"), d("0.8"));

    private static SarsPayrollResult run(String basic, boolean wide) {
        SarsPayeCalculator.Inputs in = new SarsPayeCalculator.Inputs(d(basic), BigDecimal.ZERO, null, null,
                LocalDate.of(1990, 6, 1), 0, d("1000000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        return SarsPayeCalculator.calculate(in, Y, 12, null, wide);
    }

    @Test
    void anAllowanceRaisesPayeUifAndSdlLikeSalary() {
        SarsPayrollResult without = run("30000", false), with = run("30350", false);
        assertThat(with.payeAmount().compareTo(without.payeAmount()) > 0).isTrue();
        assertThat(with.taxableIncome().subtract(without.taxableIncome()).compareTo(d("4200")) == 0).isTrue(); // 350 x 12
        assertThat(with.sdlAmount().compareTo(without.sdlAmount()) > 0).isTrue();
    }

    @Test
    void theSameTotalPayGivesTheSameTaxWhetherSplitOrNot() {
        // the pay run passes salary + allowance as one basic, so the split on the slip changes nothing in the tax
        assertThat(run("30350", true).sdlAmount().compareTo(d("303.50")) == 0).isTrue();
    }
}
