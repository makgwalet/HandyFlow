package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Codes;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Plan;
import za.co.handyflow.platform.hr.domain.model.PayrollJournalRules.Totals;

import java.math.BigDecimal;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The payroll journal (audit 3.4), worked by hand. One run: earnings 50 000; PAYE 8 000; severance tax 0; UIF 177.12 each way; SDL 500;
 * medical 1 500, pension 2 000, other deductions 300; net = 50 000 - 8 000 - 177.12 - 3 800 = 38 022.88.
 */
class PayrollJournalRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final Codes CODES = new Codes("5110", "5115", "2200", "2210", "2220", "2300", "2400", "4900");
    private static final Set<String> CHART = Set.of("5110", "5115", "2200", "2210", "2220", "2300", "2400", "4900");

    private static Totals totals(String eti) {
        return new Totals(d("50000"), d("8000"), d("0"), d("177.12"), d("177.12"), d("500"), d("1500"), d("2000"), d("300"), d("38022.88"), d(eti));
    }

    private static BigDecimal debit(Plan p, String code) { return p.lines().stream().filter(l -> l.accountCode().equals(code)).map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private static BigDecimal credit(Plan p, String code) { return p.lines().stream().filter(l -> l.accountCode().equals(code)).map(l -> l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add); }
    private static boolean eq(BigDecimal a, String b) { return a.compareTo(d(b)) == 0; }

    @Test
    void theJournalHasTheExpectedLinesAndBalances() {
        Plan p = PayrollJournalRules.plan(totals("0"), CODES, CHART::contains);
        assertThat(p.ok()).isTrue();
        assertThat(eq(debit(p, "5110"), "50000")).isTrue();
        assertThat(eq(debit(p, "5115"), "677.12")).isTrue();          // employer UIF 177.12 + SDL 500
        assertThat(eq(credit(p, "2200"), "8000")).isTrue();
        assertThat(eq(credit(p, "2210"), "354.24")).isTrue();         // employee + employer UIF
        assertThat(eq(credit(p, "2220"), "500")).isTrue();
        assertThat(eq(credit(p, "2400"), "3800")).isTrue();           // 1 500 + 2 000 + 300
        assertThat(eq(credit(p, "2300"), "38022.88")).isTrue();
        assertThat(p.lines().size() == 7).isTrue();                   // no ETI line when there is no ETI
        BigDecimal dr = p.lines().stream().map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = p.lines().stream().map(l -> l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(dr.compareTo(cr) == 0 && eq(p.total(), "50677.12")).isTrue();
    }

    @Test
    void etiLowersWhatIsOwedToSarsAndBalances() {
        Plan p = PayrollJournalRules.plan(totals("1000"), CODES, CHART::contains);
        assertThat(p.ok()).isTrue();
        assertThat(eq(credit(p, "2200"), "7000")).isTrue();
        assertThat(eq(credit(p, "4900"), "1000")).isTrue();
        BigDecimal dr = p.lines().stream().map(l -> l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = p.lines().stream().map(l -> l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(dr.compareTo(cr) == 0).isTrue();
    }

    @Test
    void etiBiggerThanThePayeIsLeftForAPersonToPost() {
        Plan p = PayrollJournalRules.plan(totals("8000.01"), CODES, CHART::contains);
        assertThat(p.ok()).isFalse();
        assertThat(p.problem().contains("ETI")).isTrue();
    }

    @Test
    void severanceTaxIsOwedToSarsWithThePaye() {
        Totals t = new Totals(d("60000"), d("8000"), d("2000"), d("177.12"), d("177.12"), d("500"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, d("49822.88"), BigDecimal.ZERO);
        Plan p = PayrollJournalRules.plan(t, CODES, CHART::contains);
        assertThat(p.ok()).isTrue();
        assertThat(eq(credit(p, "2200"), "10000")).isTrue();
        assertThat(p.lines().stream().noneMatch(l -> l.accountCode().equals("2400"))).isTrue(); // no deductions line when none
    }

    @Test
    void aMissingAccountStopsItAndNamesTheLine() {
        Codes noSdl = new Codes("5110", "5115", "2200", "2210", null, "2300", "2400", null);
        Plan p = PayrollJournalRules.plan(totals("0"), noSdl, CHART::contains);
        assertThat(p.ok()).isFalse();
        assertThat(p.problem().contains("SDL payable")).isTrue();
    }

    @Test
    void anAccountNotInTheChartStopsIt() {
        Plan p = PayrollJournalRules.plan(totals("0"), CODES, c -> !c.equals("2220"));
        assertThat(p.ok()).isFalse();
        assertThat(p.problem().contains("2220") && p.problem().contains("chart of accounts")).isTrue();
    }

    @Test
    void anAccountForALineWithNoAmountIsNotNeeded() {
        Codes noDeductionsOrEti = new Codes("5110", "5115", "2200", "2210", "2220", "2300", null, null);
        Totals t = new Totals(d("10000"), d("1000"), d("0"), d("100"), d("100"), d("0"), d("0"), d("0"), d("0"), d("8900"), d("0"));
        Plan p = PayrollJournalRules.plan(t, noDeductionsOrEti, CHART::contains);
        assertThat(p.ok()).isTrue();
        assertThat(eq(debit(p, "5115"), "100")).isTrue();
        assertThat(p.lines().stream().noneMatch(l -> l.accountCode().equals("2220"))).isTrue();  // no SDL, so no SDL line
    }

    @Test
    void payslipsThatDoNotAddUpAreNotPosted() {
        Totals off = new Totals(d("50000"), d("8000"), d("0"), d("177.12"), d("177.12"), d("500"), d("1500"), d("2000"), d("300"), d("38000.00"), d("0"));
        Plan p = PayrollJournalRules.plan(off, CODES, CHART::contains);
        assertThat(p.ok()).isFalse();
        assertThat(p.problem().contains("does not equal earnings less deductions")).isTrue();
        // a cent out is still accepted
        Totals cent = new Totals(d("50000"), d("8000"), d("0"), d("177.12"), d("177.12"), d("500"), d("1500"), d("2000"), d("300"), d("38022.89"), d("0"));
        assertThat(PayrollJournalRules.plan(cent, CODES, CHART::contains).ok()).isTrue();
    }

    @Test
    void anEmptyRunHasNothingToPost() {
        Totals zero = new Totals(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        assertThat(PayrollJournalRules.plan(zero, CODES, CHART::contains).ok()).isFalse();
    }

    @Test
    void codesAndReasonsAreChecked() {
        assertThat(PayrollJournalRules.codeProblem(null) == null && PayrollJournalRules.codeProblem("  ") == null && PayrollJournalRules.codeProblem("5110") == null).isTrue();
        assertThat(PayrollJournalRules.codeProblem("51 10") != null).isTrue();
        assertThat(PayrollJournalRules.codeProblem("1".repeat(21)) != null).isTrue();
        assertThat(PayrollJournalRules.reasonProblem(" ab ") != null && PayrollJournalRules.reasonProblem(null) != null).isTrue();
        assertThat(PayrollJournalRules.reasonProblem("agreed with accountant") == null).isTrue();
    }
}
