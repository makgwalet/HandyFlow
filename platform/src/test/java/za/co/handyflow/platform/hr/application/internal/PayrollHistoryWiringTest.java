package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A pay run reads each person's history once for the company, with the same conditions the payslip queries always used (audit 3.9). */
class PayrollHistoryWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void theHistoryIsReadAfterOldPayslipsAreRemovedAndFlushed() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        int del = s.indexOf("payslipRepo.deleteAll(existing)"), flush = s.indexOf("payslipRepo.flush();"), ytd = s.indexOf("ytdBy = history.ytd(tenantId, taxYear)");
        int loop = s.indexOf("for (HrEmployee emp : employees) {\n            MedicalSchemeRules.Members m");
        assertThat(del > 0 && flush > del && ytd > flush && loop > ytd).isTrue();
        assertThat(s.contains("payRunRepo.flush();")).isTrue();
        assertThat(s.contains("if (averaging) regularBy = history.regular(tenantId, taxYear, run.getPayDate(), run.getId());")).isTrue();
        assertThat(s.contains("etiBefore = history.etiMonthsBefore(tenantId, run.getPayDate());")).isTrue();
        assertThat(s.contains("history.etiClaimedInMonth(tenantId, run.getPeriodEnd().withDayOfMonth(1), run.getPeriodEnd().withDayOfMonth(run.getPeriodEnd().lengthOfMonth()), run.getId())")).isTrue();
    }

    @Test
    void withoutTheServiceTheOldPerPayslipQueriesAreStillUsed() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        assertThat(s.contains("PayrollHistoryService history;")).isTrue();
        assertThat(s.contains("ytdBefore != null ? ytdBefore.gross() : payslipRepo.sumYtdGross(emp.getId(), taxYear, slip.getId())")).isTrue();
        assertThat(s.contains("ytdBefore != null ? ytdBefore.paye()  : payslipRepo.sumYtdPaye(emp.getId(), taxYear, slip.getId())")).isTrue();
        assertThat(s.contains("ytdBefore != null ? ytdBefore.uif()   : payslipRepo.sumYtdUif(emp.getId(), taxYear, slip.getId())")).isTrue();
        assertThat(s.contains("before != null ? before.taxable() : payslipRepo.sumRegularTaxable(")).isTrue();
        assertThat(s.contains("before != null ? before.paye() : payslipRepo.sumRegularPaye(")).isTrue();
        assertThat(s.contains("etiSameMonth != null ? etiSameMonth.getOrDefault(emp.getId(), 0L)")).isTrue();
        assertThat(s.contains("etiBefore != null ? etiBefore.getOrDefault(emp.getId(), 0L) : payslipRepo.etiMonthsBefore(")).isTrue();
    }

    @Test
    void theGroupedQueriesKeepTheConditionsOfTheOnesTheyReplace() throws IOException {
        String h = read(MAIN + "application/internal/PayrollHistoryService.java"), r = read(MAIN + "domain/repository/HrPayslipRepository.java");
        // year to date: the tax year, cancelled runs left out
        assertThat(h.split("p.tax_year = \\?", -1).length - 1 == 2 && h.contains("p.pay_run_id NOT IN (SELECT r.id FROM hr_pay_runs r WHERE r.status = 'CANCELLED')")).isTrue();
        assertThat(r.contains("AND p.payRunId NOT IN (SELECT r.id FROM HrPayRun r WHERE r.status = 'CANCELLED')")).isTrue();
        // averaging: not cancelled, paid on or before the date, never this run
        assertThat(h.contains("r.status <> 'CANCELLED' AND r.pay_date <= ? AND r.id <> ?")).isTrue();
        assertThat(r.contains("r.status <> 'CANCELLED' AND r.payDate <= :before AND r.id <> :exceptRunId")).isTrue();
        // incentive months used: strictly before the pay date; claimed this month: other runs ending within the month
        assertThat(h.contains("r.status <> 'CANCELLED' AND r.pay_date < ?")).isTrue();
        assertThat(r.contains("r.status <> 'CANCELLED' AND r.payDate < :before")).isTrue();
        assertThat(h.contains("r.id <> ? AND r.period_end >= ? AND r.period_end <= ?")).isTrue();
        assertThat(r.contains("r.id <> :exceptRunId") && r.contains("r.periodEnd >= :monthStart AND r.periodEnd <= :monthEnd")).isTrue();
        // each is limited to the company, and nothing here writes
        assertThat(h.split("p.tenant_id = \\?", -1).length - 1 == 4).isTrue();
        assertThat(h.contains("INSERT") || h.contains("UPDATE") || h.contains("DELETE")).isFalse();
        assertThat(h.contains("readOnly = true")).isTrue();
    }

    @Test
    void anIndexServesTheGroupedReadAndChangesNoData() throws IOException {
        String sql = read("src/main/resources/db/migration/V1463__hr_payslips_history_index.sql");
        assertThat(sql.contains("CREATE INDEX IF NOT EXISTS idx_hr_payslips_tenant_taxyear ON hr_payslips (tenant_id, tax_year, employee_id)")).isTrue();
        assertThat(sql.contains("INSERT") || sql.contains("UPDATE hr_") || sql.contains("DELETE") || sql.contains("ALTER")).isFalse();
    }
}
