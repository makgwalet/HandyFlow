package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

class PayeAveragingRulesTest {
    // A simple stand-in for the statutory tax: nothing under 100 000 a year, 20% above it.
    private static final UnaryOperator<BigDecimal> TAX = a -> a.compareTo(bd("100000")) <= 0 ? bd("0") : a.subtract(bd("100000")).multiply(bd("0.20"));
    private static final LocalDate START = LocalDate.of(2025, 3, 1);

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void monthsCountFromTheTaxYearStart() {
        assertEquals(1, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 3, 25), 12));
        assertEquals(9, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 11, 25), 12));
        assertEquals(12, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2026, 2, 27), 12));
    }
    @Test void aMidYearStarterCountsFromTheirStart() {
        assertEquals(2, PayeAveragingRules.periodsElapsed(START, LocalDate.of(2025, 10, 10), LocalDate.of(2025, 11, 25), 12));
    }
    @Test void aStarterBeforeTheTaxYearCountsFromTheTaxYear() {
        assertEquals(9, PayeAveragingRules.periodsElapsed(START, LocalDate.of(2020, 1, 1), LocalDate.of(2025, 11, 25), 12));
    }
    @Test void weeklyAndFortnightlyCountBlocksOfDays() {
        assertEquals(1, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 3, 7), 52));
        assertEquals(2, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 3, 8), 52));
        assertEquals(1, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 3, 14), 26));
        assertEquals(2, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 3, 15), 26));
    }
    @Test void neverBelowOneOrAboveTheYear() {
        assertEquals(1, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2025, 2, 1), 12));
        assertEquals(52, PayeAveragingRules.periodsElapsed(START, null, LocalDate.of(2027, 1, 1), 52));
    }
    @Test void samePayEveryPeriodGivesThePeriodicFigure() {
        // 12 000 a month = 144 000 a year, tax 8 800 a year, 733.33 a month.
        BigDecimal first = PayeAveragingRules.paye(bd("12000"), bd("0"), bd("0"), 1, 12, TAX);
        assertEquals(0, first.compareTo(bd("733.33")));
        BigDecimal second = PayeAveragingRules.paye(bd("12000"), bd("12000"), first, 2, 12, TAX);
        assertEquals(0, second.compareTo(bd("733.34")));
    }
    @Test void aLowerMonthPaysLessAndNeverRefunds() {
        BigDecimal paid = PayeAveragingRules.paye(bd("12000"), bd("0"), bd("0"), 1, 12, TAX);
        BigDecimal low = PayeAveragingRules.paye(bd("2000"), bd("12000"), paid, 2, 12, TAX);
        assertEquals(0, low.compareTo(bd("0.00")));
    }
    @Test void aStarterPartWayThroughIsAnnualisedOverTheirOwnPeriods() {
        // Started this month on 12 000: one period, the same as a full-year employee's first month.
        BigDecimal paye = PayeAveragingRules.paye(bd("12000"), bd("0"), bd("0"), 1, 12, TAX);
        assertEquals(0, paye.compareTo(bd("733.33")));
    }
    @Test void weeklyPayAveragesOverWeeks() {
        // 2 769.23 a week is about 144 000 a year.
        BigDecimal paye = PayeAveragingRules.paye(bd("2769.23"), bd("0"), bd("0"), 1, 52, TAX);
        assertEquals(0, paye.compareTo(bd("169.23")));
    }
    @Test void bonusTaxIsTheExtraTheYearBears() {
        // Annualised pay 144 000, a 50 000 bonus on top: the extra tax is 20% of 50 000.
        BigDecimal tax = PayeAveragingRules.annualPaymentTax(bd("12000"), bd("0"), 1, 12, bd("50000"), TAX);
        assertEquals(0, tax.compareTo(bd("10000.00")));
    }
    @Test void noBonusNoExtraTax() {
        assertEquals(0, PayeAveragingRules.annualPaymentTax(bd("12000"), bd("0"), 1, 12, bd("0"), TAX).compareTo(bd("0")));
        assertEquals(0, PayeAveragingRules.annualPaymentTax(bd("12000"), bd("0"), 1, 12, null, TAX).compareTo(bd("0")));
    }
    @Test void methodNames() {
        assertTrue(PayeAveragingRules.valid("PERIODIC"));
        assertTrue(PayeAveragingRules.valid("AVERAGING"));
        assertFalse(PayeAveragingRules.valid("other"));
        assertFalse(PayeAveragingRules.valid(null));
    }
    @Test void zeroPeriodsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> PayeAveragingRules.paye(bd("1"), bd("0"), bd("0"), 0, 12, TAX));
    }
}
