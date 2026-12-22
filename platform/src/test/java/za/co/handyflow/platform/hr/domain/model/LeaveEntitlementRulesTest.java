package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Leave entitlement figures (audit 3.6). Standard figures must give exactly what the fixed rules gave before. */
class LeaveEntitlementRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static boolean eq(BigDecimal a, String b) { return a.compareTo(d(b)) == 0; }

    private static final LocalDate START = LocalDate.of(2025, 3, 3);
    private static final LocalDate LEDGER = LocalDate.of(2025, 1, 1);

    @Test
    void theStandardFiguresAreGivenWhenNothingIsSet() {
        var f = LeaveEntitlementRules.resolve(null, null);
        assertThat(eq(f.annual(), "15") && eq(f.sick(), "30") && eq(f.family(), "3")).isTrue();
    }

    @Test
    void anEmployeesOwnFigureBeatsTheCompanysWhichBeatsTheStandard() {
        var company = new LeaveEntitlementRules.Figures(d("18"), d("36"), null);
        var own = new LeaveEntitlementRules.Figures(d("21"), null, null);
        var f = LeaveEntitlementRules.resolve(own, company);
        assertThat(eq(f.annual(), "21") && eq(f.sick(), "36") && eq(f.family(), "3")).isTrue();
    }

    @Test
    void standardFiguresEarnExactlyWhatTheOldRulesEarned() {
        for (int day = 0; day < 700; day += 7) {
            LocalDate asOf = START.plusDays(day);
            int year = asOf.getYear();
            assertThat(LeaveRules.annualEarned(START, LEDGER, year, asOf).compareTo(LeaveRules.annualEarned(START, LEDGER, year, asOf, d("15"))) == 0).isTrue();
            assertThat(LeaveRules.sickEarned(START, asOf).compareTo(LeaveRules.sickEarned(START, asOf, d("30"))) == 0).isTrue();
            assertThat(LeaveRules.familyEarned(START, year, asOf).compareTo(LeaveRules.familyEarned(START, year, asOf, d("3"))) == 0).isTrue();
        }
    }

    @Test
    void theOldAnnualFormulaStillHoldsAtFifteen() {
        // 1 day for every 17 weekdays, rounded down to two decimals, at most 15.
        for (int w = 0; w <= 400; w++) {
            BigDecimal old = BigDecimal.valueOf(w).divide(BigDecimal.valueOf(17), 2, java.math.RoundingMode.DOWN).min(d("15"));
            assertThat(LeaveEntitlementRules.annualEarned(w, d("15")).compareTo(old) == 0).isTrue();
        }
    }

    @Test
    void aBiggerEntitlementIsEarnedAtTheScaledPaceAndStopsAtTheFigure() {
        // 255 weekdays is a full year at 15 days; at 21 days a full year earns 21.
        assertThat(eq(LeaveEntitlementRules.annualEarned(255, d("21")), "21.00")).isTrue();
        assertThat(eq(LeaveEntitlementRules.annualEarned(300, d("21")), "21")).isTrue();
        assertThat(eq(LeaveEntitlementRules.annualEarned(17, d("21")), "1.40")).isTrue();   // 17 x 21 / 255
        assertThat(eq(LeaveEntitlementRules.annualEarned(100, d("18")), "7.05")).isTrue();  // 1800 / 255 = 7.0588 down
    }

    @Test
    void sickLeaveInTheFirstSixMonthsScalesWithTheCycleAndThenIsTheFullFigure() {
        assertThat(eq(LeaveEntitlementRules.sickEarnedFirstSixMonths(52, d("30")), "2")).isTrue();   // 52 / 26
        assertThat(eq(LeaveEntitlementRules.sickEarnedFirstSixMonths(52, d("36")), "2")).isTrue();   // 52 x 36 / 780 = 2.4 down
        assertThat(eq(LeaveEntitlementRules.sickEarnedFirstSixMonths(130, d("36")), "6")).isTrue();  // 6.0
        assertThat(eq(LeaveEntitlementRules.sickEarnedFirstSixMonths(25, d("30")), "0")).isTrue();   // not yet a full day
        assertThat(eq(LeaveEntitlementRules.sickEarnedFirstSixMonths(26, d("30")), "1")).isTrue();
        LocalDate laterOn = START.plusMonths(8);
        assertThat(eq(LeaveRules.sickEarned(START, laterOn, d("36")), "36")).isTrue();
    }

    @Test
    void familyLeaveUsesTheFigureOnceFourMonthsAreServed() {
        assertThat(eq(LeaveRules.familyEarned(START, 2025, START.plusMonths(5), d("5")), "5")).isTrue();
        assertThat(eq(LeaveRules.familyEarned(START, 2025, START.plusMonths(1), d("5")), "0")).isTrue();
    }

    @Test
    void figuresMustBeSensible() {
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(d("0"), null, null)) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(d("-1"), null, null)) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(d("61"), null, null)) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(null, d("181"), null)) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(null, null, d("31"))) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(d("1.234"), null, null)) != null).isTrue();
        assertThat(LeaveEntitlementRules.problem(new LeaveEntitlementRules.Figures(d("21"), d("36"), d("5"))) == null).isTrue();
        assertThat(LeaveEntitlementRules.problem(LeaveEntitlementRules.Figures.NONE) == null).isTrue();
    }

    @Test
    void aChangeNeedsAReason() {
        assertThat(LeaveEntitlementRules.reasonProblem(null) != null).isTrue();
        assertThat(LeaveEntitlementRules.reasonProblem("  ab ") != null).isTrue();
        assertThat(LeaveEntitlementRules.reasonProblem("Contract says 21 days") == null).isTrue();
    }

    @Test
    void countingBySchedulePicksTheScheduleDaysAndSkipsHolidays() {
        // Monday 2026-06-01 to Sunday 2026-06-07. A Monday-to-Saturday schedule counts six days; a holiday on Wednesday takes one off.
        Set<DayOfWeek> sixDays = Set.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        LocalDate from = LocalDate.of(2026, 6, 1), to = LocalDate.of(2026, 6, 7);
        assertThat(LeaveRules.workingDays(from, to, Set.of(), sixDays).size() == 6).isTrue();
        assertThat(LeaveRules.workingDays(from, to, Set.of(LocalDate.of(2026, 6, 3)), sixDays).size() == 5).isTrue();
        assertThat(LeaveRules.workingDays(from, to, Set.of()).size() == 5).isTrue();   // Monday to Friday as before
        List<LocalDate> none = LeaveRules.workingDays(from, to, Set.of(), Set.of());
        assertThat(none.isEmpty()).isTrue();
    }
}
