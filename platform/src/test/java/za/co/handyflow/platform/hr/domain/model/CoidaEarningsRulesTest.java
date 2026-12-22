package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.CoidaEarningsRules.Person;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Test figures are made up, not the Fund's. */
class CoidaEarningsRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static Person p(String no, String last, String id, String earnings) { return new Person(no, last, "Pat", id, null, d(earnings)); }
    private static List<Integer> counts(int n) { return new ArrayList<>(Collections.nCopies(12, n)); }

    @Test
    void thePeriodRunsFromMarchToTheLastDayOfFebruary() {
        assertThat(CoidaEarningsRules.periodStart(2027)).isEqualTo(LocalDate.of(2026, 3, 1));
        assertThat(CoidaEarningsRules.periodEnd(2027)).isEqualTo(LocalDate.of(2027, 2, 28));
        assertThat(CoidaEarningsRules.periodEnd(2028)).isEqualTo(LocalDate.of(2028, 2, 29));
        List<YearMonth> m = CoidaEarningsRules.months(2027);
        assertThat(m.size() == 12).isTrue();
        assertThat(m.get(0)).isEqualTo(YearMonth.of(2026, 3));
        assertThat(m.get(11)).isEqualTo(YearMonth.of(2027, 2));
    }

    @Test
    void theMaximumMustBeGivenAndSensible() {
        assertThat(CoidaEarningsRules.capProblem(null) != null).isTrue();
        assertThat(CoidaEarningsRules.capProblem(d("0")) != null).isTrue();
        assertThat(CoidaEarningsRules.capProblem(d("-5")) != null).isTrue();
        assertThat(CoidaEarningsRules.capProblem(d("100000001")) != null).isTrue();
        assertThat(CoidaEarningsRules.capProblem(d("100000000")) == null).isTrue();
        assertThat(CoidaEarningsRules.capProblem(d("500000")) == null).isTrue();
        assertThat(CoidaEarningsRules.yearProblem(1999) != null).isTrue();
        assertThat(CoidaEarningsRules.yearProblem(2027) == null).isTrue();
        assertThat(CoidaEarningsRules.yearProblem(2000) == null).isTrue();
        assertThat(CoidaEarningsRules.yearProblem(2100) == null).isTrue();
        assertThat(CoidaEarningsRules.yearProblem(2101) != null).isTrue();
        boolean refused = false;
        try { CoidaEarningsRules.build(List.of(), null, counts(1)); } catch (IllegalArgumentException e) { refused = true; }
        assertThat(refused).isTrue();
    }

    @Test
    void earningsAreHeldToTheMaximumPerPerson() {
        var r = CoidaEarningsRules.build(List.of(p("E1", "Dube", "8001015009087", "700000.00"), p("E2", "Zulu", "8001015009087", "300000.50"), p("E3", "Ng", "8001015009087", "500000")), d("500000"), counts(3));
        assertThat(r.rows().get(0).counted().compareTo(d("500000")) == 0).isTrue();
        assertThat(r.rows().get(0).overMaximum()).isTrue();
        assertThat(r.rows().get(1).counted().compareTo(d("300000.50")) == 0).isTrue();
        assertThat(r.rows().get(1).overMaximum()).isFalse();
        assertThat(r.rows().get(2).overMaximum()).isFalse();   // exactly the maximum is not over it
        assertThat(r.totalPaid().compareTo(d("1500000.50")) == 0).isTrue();
        assertThat(r.totalCounted().compareTo(d("1300000.50")) == 0).isTrue();
        assertThat(r.overMaximum() == 1).isTrue();
        assertThat(r.people() == 3).isTrue();
    }

    @Test
    void aNegativeTotalCountsAsNothing() {
        var r = CoidaEarningsRules.build(List.of(p("E1", "Dube", "8001015009087", "-100")), d("500000"), counts(1));
        assertThat(r.rows().get(0).counted().signum() == 0).isTrue();
        assertThat(r.totalCounted().signum() == 0).isTrue();
    }

    @Test
    void theAverageIsOverTwelveMonths() {
        List<Integer> c = counts(0); c.set(0, 12); c.set(1, 13);
        assertThat(CoidaEarningsRules.build(List.of(), d("1"), c).averageEmployees().compareTo(d("2.1")) == 0).isTrue();   // 25 / 12
        assertThat(CoidaEarningsRules.build(List.of(), d("1"), counts(10)).averageEmployees().compareTo(d("10.0")) == 0).isTrue();
        assertThat(CoidaEarningsRules.build(List.of(), d("1"), List.of(12)).averageEmployees().compareTo(d("1.0")) == 0).isTrue();   // missing months count as none
    }

    @Test
    void aPersonWithNoIdentityIsFlagged() {
        var r = CoidaEarningsRules.build(List.of(p("E1", "Dube", null, "1"), p("E2", "Zulu", "8001015009087", "1")), d("500000"), counts(2));
        assertThat(r.rows().get(0).check()).isEqualTo(CoidaEarningsRules.NO_IDENTITY);
        assertThat(r.rows().get(1).check() == null).isTrue();
    }

    @Test
    void theFileHoldsTheTotalsAndNeutralisesFormulas() {
        var r = CoidaEarningsRules.build(List.of(new Person("E1", "=cmd", "A,B", "8001015009087", null, d("1000"))), d("500"), counts(1));
        String csv = CoidaEarningsRules.csv(r, 2027);
        assertThat(csv.contains("'=cmd")).isTrue();
        assertThat(csv.contains("\"A,B\"")).isTrue();
        assertThat(csv.contains("8001015009087")).isTrue();
        assertThat(csv.contains("Total,,,,,1000.00,500.00,1,")).isTrue();
        assertThat(csv.contains("Average number of people paid in the twelve months,1.0")).isTrue();
        assertThat(csv.contains("2026-03-01 to 2027-02-28")).isTrue();
        assertThat(CoidaEarningsRules.filename(2027)).isEqualTo("COIDA-earnings-2026-03-to-2027-02.csv");
    }
}
