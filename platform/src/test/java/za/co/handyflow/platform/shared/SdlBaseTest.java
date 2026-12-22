package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.StatutoryYearRules.Bracket;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The SDL base choice (audit 3.2). Worked by hand: R30 000 pay, R5 000 employer medical, R4 000 travel at 80% taxable. */
class SdlBaseTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final StatutoryYearRules Y2027 = new StatutoryYearRules(2027,
            LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
            List.of(new Bracket(d("0"), d("245100"), d("0"), d("18")),
                    new Bracket(d("245100"), null, d("44118"), d("26"))),
            d("17820"), d("9765"), d("3249"), d("376"), d("376"), d("254"),
            d("17712"), d("0.01"), d("0.01"), d("0.01"), d("500000"), d("430000"), d("0.275"), d("0.8"));

    private static SarsPayeCalculator.Inputs in(String annualPayroll, String irregular) {
        return new SarsPayeCalculator.Inputs(d("30000"), d("4000"), null, null, LocalDate.of(1990, 6, 1), 0, d(annualPayroll),
                d("5000"), BigDecimal.ZERO, BigDecimal.ZERO, d(irregular));
    }

    @Test
    void narrowBaseIsPayAloneAsBefore() {
        SarsPayrollResult r = SarsPayeCalculator.calculate(in("1000000", "0"), Y2027);
        assertThat(r.sdlAmount().compareTo(d("300.00")) == 0).isTrue();
        assertThat(SarsPayeCalculator.calculate(in("1000000", "0"), Y2027, 12, null, false).sdlAmount().compareTo(d("300.00")) == 0).isTrue();
    }

    @Test
    void wideBaseAddsTaxableTravelAndEmployerBenefits() {
        SarsPayrollResult r = SarsPayeCalculator.calculate(in("1000000", "0"), Y2027, 12, null, true);
        // 30 000 + 4 000 x 80% + 5 000 = 38 200
        assertThat(r.sdlAmount().compareTo(d("382.00")) == 0).isTrue();
    }

    @Test
    void wideBaseKeepsTheBonusAndRetirementIn() {
        var withRetirement = new SarsPayeCalculator.Inputs(d("30000"), null, null, null, LocalDate.of(1990, 6, 1), 0, d("1000000"),
                BigDecimal.ZERO, d("2000"), d("500"), d("10000"));
        assertThat(SarsPayeCalculator.sdlBase(withRetirement, Y2027, true).compareTo(d("42500")) == 0).isTrue();
        assertThat(SarsPayeCalculator.sdlBase(withRetirement, Y2027, false).compareTo(d("40000")) == 0).isTrue();
    }

    @Test
    void uifAndPayeDoNotChange() {
        SarsPayrollResult narrow = SarsPayeCalculator.calculate(in("1000000", "0"), Y2027, 12, null, false);
        SarsPayrollResult wide = SarsPayeCalculator.calculate(in("1000000", "0"), Y2027, 12, null, true);
        assertThat(wide.uifEmployee().compareTo(narrow.uifEmployee()) == 0).isTrue();
        assertThat(wide.uifEmployer().compareTo(narrow.uifEmployer()) == 0).isTrue();
        assertThat(wide.payeAmount().compareTo(narrow.payeAmount()) == 0).isTrue();
    }

    @Test
    void underTheThresholdNoSdlEitherWay() {
        assertThat(SarsPayeCalculator.calculate(in("500000", "0"), Y2027, 12, null, true).sdlAmount().signum() == 0).isTrue();
    }

    @Test
    void uifBaseStaysPayEvenWhenBenefitsWouldLiftItOverTheCeiling() {
        var low = new SarsPayeCalculator.Inputs(d("10000"), d("4000"), null, null, LocalDate.of(1990, 6, 1), 0, d("1000000"),
                d("5000"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        SarsPayrollResult wide = SarsPayeCalculator.calculate(low, Y2027, 12, null, true);
        assertThat(wide.uifEmployee().compareTo(d("100.00")) == 0).isTrue();
        assertThat(wide.sdlAmount().compareTo(d("182.00")) == 0).isTrue();   // 10 000 + 3 200 + 5 000 = 18 200
    }
}
