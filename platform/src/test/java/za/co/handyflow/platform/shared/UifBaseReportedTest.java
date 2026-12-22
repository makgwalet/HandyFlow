package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.StatutoryYearRules.Bracket;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The calculator reports the remuneration UIF was worked out on, and the payslip keeps it (audit 3.2). Test figures are made up, not tax figures. */
class UifBaseReportedTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static final StatutoryYearRules Y = new StatutoryYearRules(2027,
            LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28),
            List.of(new Bracket(d("0"), d("245100"), d("0"), d("18")), new Bracket(d("245100"), null, d("44118"), d("26"))),
            d("17820"), d("9765"), d("3249"), d("376"), d("376"), d("254"),
            d("17712"), d("0.01"), d("0.01"), d("0.01"), d("500000"), d("430000"), d("0.275"), d("0.8"));

    private static SarsPayrollResult run(String basic, String irregular) {
        SarsPayeCalculator.Inputs in = new SarsPayeCalculator.Inputs(d(basic), BigDecimal.ZERO, null, null, LocalDate.of(1990, 6, 1), 0, d("1000000"),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, d(irregular));
        return SarsPayeCalculator.calculate(in, Y, 12, null, false);
    }

    @Test
    void theBaseIsPayUnderTheCeilingAndGivesBackTheUif() {
        SarsPayrollResult r = run("10000", "0");
        assertThat(r.uifBase().compareTo(d("10000")) == 0).isTrue();
        assertThat(r.uifBase().multiply(Y.uifRateEmployee()).setScale(2, java.math.RoundingMode.HALF_UP).compareTo(r.uifEmployee()) == 0).isTrue();
    }

    @Test
    void pastTheCeilingTheBaseIsTheCeiling() {
        SarsPayrollResult r = run("30000", "0");
        assertThat(r.uifBase().compareTo(Y.uifMonthlyCeiling()) == 0).isTrue();
    }

    @Test
    void aBonusIsInTheBaseInTheMonthItIsPaid() {
        SarsPayrollResult r = run("10000", "3000");
        assertThat(r.uifBase().compareTo(d("13000")) == 0).isTrue();
    }

    @Test
    void theOlderResultShapeStillWorksWithNoBase() {
        SarsPayrollResult r = new SarsPayrollResult(d("1"), d("0"), d("0"), d("0"), d("0"), d("0.01"), d("0.01"), d("0"), d("12"), d("0"), d("0"), d("0"), d("0"), d("0"), 2027);
        assertThat(r.uifBase() == null).isTrue();
    }

    @Test
    void theBaseIsKeptOnThePayslipAndUsedForTheDeclaration() throws Exception {
        String root = "src/main/java/za/co/handyflow/platform/";
        String slip = Files.readString(Path.of(root + "hr/domain/model/HrPayslip.java"));
        assertThat(slip.contains("@Column(name = \"uif_base\")")).isTrue();
        String svc = Files.readString(Path.of(root + "hr/application/internal/PayrollService.java"));
        assertThat(svc.contains("slip.setUifBase(result.uifBase());")).isTrue();
        String eng = Files.readString(Path.of(root + "hr/application/internal/PayrollEngine.java"));
        assertThat(eng.contains("noticePay, r.uifBase());")).isTrue();
        assertThat(eng.contains("full.noticePay(), full.uifBase());")).isTrue();
        String decl = Files.readString(Path.of(root + "hr/application/internal/UifDeclarationService.java"));
        assertThat(decl.contains("if (s.getUifBase() != null)")).isTrue();
        assertThat(decl.contains("derived++;")).isTrue();
        assertThat(decl.contains("if (derived > 0) problems.add(")).isTrue();
        assertThat(decl.contains("payslips were made before the remuneration subject to UIF was kept")).isTrue();
        String calc = Files.readString(Path.of(root + "shared/SarsPayeCalculator.java"));
        assertThat(calc.contains("r.taxYear(), uifBase);")).isTrue();
    }
}
