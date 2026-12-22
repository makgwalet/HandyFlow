package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Centre;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Codes;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Plan;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Totals;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The payroll journal split by cost centre (audit 3.13). The same run as PayrollJournalRulesTest: earnings 50 000, employer UIF 177.12 and SDL 500
 * (677.12). OPS holds earnings 30 000 and employer cost 400; CAR holds 12 000 and 160; the rest (8 000 and 117.12) belongs to nobody.
 */
class PayrollJournalCentreTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static boolean eq(BigDecimal a, String b) { return a.compareTo(d(b)) == 0; }

    private static final Codes CODES = new Codes("5110", "5115", "2200", "2210", "2220", "2300", "2400", "4900");
    private static final Set<String> CHART = Set.of("5110", "5115", "5120", "5121", "5130", "2200", "2210", "2220", "2300", "2400", "4900");
    private static final Totals T = new Totals(d("50000"), d("8000"), d("0"), d("177.12"), d("177.12"), d("500"), d("1500"), d("2000"), d("300"), d("38022.88"), d("0"));

    private static BigDecimal debit(Plan p, String key) { return p.lines().stream().filter(l -> l.key().equals(key)).map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private static BigDecimal credit(Plan p, String code) { return p.lines().stream().filter(l -> l.accountCode().equals(code)).map(l -> l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add); }

    private static final List<Centre> TWO = List.of(new Centre("OPS", "5120", "5121", d("30000"), d("400")), new Centre("CAR", "5130", null, d("12000"), d("160")));

    @Test
    void noCostCentresGivesTheSameJournalAsBefore() {
        Plan a = PayrollJournalRules.plan(T, CODES, CHART::contains), b = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of());
        assertThat(a.ok() && b.ok() && a.lines().equals(b.lines()) && a.lines().size() == 7).isTrue();
    }

    @Test
    void eachMappedCentreGetsItsOwnLinesAndTheRestStaysOnTheCompanysAccounts() {
        Plan p = PayrollJournalRules.plan(T, CODES, CHART::contains, TWO);
        assertThat(p.ok()).isTrue();
        assertThat(eq(debit(p, "salaries:OPS"), "30000") && eq(debit(p, "salaries:CAR"), "12000") && eq(debit(p, "salaries"), "8000")).isTrue();
        assertThat(eq(debit(p, "employer-cost:OPS"), "400") && eq(debit(p, "employer-cost:CAR"), "160") && eq(debit(p, "employer-cost"), "117.12")).isTrue();
        // OPS uses its own two accounts; CAR has no employer-cost account of its own, so the company's 5115 is used for it
        assertThat(p.lines().stream().filter(l -> l.key().equals("employer-cost:CAR")).allMatch(l -> l.accountCode().equals("5115"))).isTrue();
        assertThat(p.lines().stream().filter(l -> l.key().equals("salaries:OPS")).allMatch(l -> l.accountCode().equals("5120"))).isTrue();
        assertThat(p.lines().stream().filter(l -> l.key().equals("employer-cost:OPS")).allMatch(l -> l.accountCode().equals("5121"))).isTrue();
        assertThat(p.lines().stream().filter(l -> l.key().equals("salaries:CAR")).allMatch(l -> l.label().contains("(CAR)"))).isTrue();
        // what is owed to SARS, to others and to employees is not split
        assertThat(eq(credit(p, "2200"), "8000") && eq(credit(p, "2300"), "38022.88") && eq(credit(p, "2400"), "3800")).isTrue();
        BigDecimal dr = p.lines().stream().map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = p.lines().stream().map(l -> l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(dr.compareTo(cr) == 0 && eq(p.total(), "50677.12")).isTrue();
    }

    @Test
    void aCentreThatTakesEverythingLeavesNoCompanyLine() {
        Plan p = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of(new Centre("ALL", "5120", "5121", d("50000"), d("677.12"))));
        assertThat(p.ok() && p.lines().stream().noneMatch(l -> l.key().equals("salaries") || l.key().equals("employer-cost"))).isTrue();
    }

    @Test
    void aCentreWithNoAccountAnywhereIsAskedForByName() {
        Codes noEmployer = new Codes("5110", null, "2200", "2210", "2220", "2300", "2400", "4900");
        Plan p = PayrollJournalRules.plan(T, noEmployer, CHART::contains, List.of(new Centre("CAR", "5130", null, d("12000"), d("160"))));
        assertThat(!p.ok() && p.problem().contains("Employer UIF and SDL (CAR)")).isTrue();
    }

    @Test
    void anAccountNotInTheChartIsRefused() {
        Plan p = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of(new Centre("OPS", "9999", null, d("30000"), d("400"))));
        assertThat(!p.ok() && p.problem().contains("9999")).isTrue();
    }

    @Test
    void centresCannotHoldMoreThanTheRun() {
        Plan a = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of(new Centre("OPS", "5120", null, d("50000.02"), d("1"))));
        Plan b = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of(new Centre("OPS", "5120", null, d("1"), d("677.14"))));
        assertThat(!a.ok() && a.problem().contains("more than the pay run holds")).isTrue();
        assertThat(!b.ok() && b.problem().contains("more than the pay run holds")).isTrue();
        // a difference inside the one-cent tolerance is not a negative company line
        Plan edge = PayrollJournalRules.plan(T, CODES, CHART::contains, List.of(new Centre("OPS", "5120", "5121", d("50000.01"), d("677.12"))));
        assertThat(edge.ok() && edge.lines().stream().allMatch(l -> l.debit().signum() >= 0 && l.credit().signum() >= 0)).isTrue();
    }
}
