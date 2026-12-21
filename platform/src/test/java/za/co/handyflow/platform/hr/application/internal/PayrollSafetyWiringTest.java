package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Source checks for the pay run safety rules: overlap, non-monthly staff, part-month deductions and the kept warnings. */
class PayrollSafetyWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String file) throws IOException { return Files.readString(HR.resolve(file)); }

    private static int count(String text, String part) { return text.split(java.util.regex.Pattern.quote(part), -1).length - 1; }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        assertThat(a).as(from).isGreaterThan(-1);
        int b = text.indexOf(to, a + from.length());
        assertThat(b).as(to).isGreaterThan(-1);
        return text.substring(a, b);
    }

    @Test
    void aSecondRunForTheSamePeriodIsRefusedBeforeAnythingIsSaved() throws IOException {
        String svc = read("application/internal/PayrollService.java");
        String create = between(svc, "public PayRunResponse createPayRun(", "public PayRunResponse processPayRun(");
        assertThat(create).contains("PayRunSafetyRules.overlapProblem(payRunRepo.countOverlapping(tenantId, req.periodStart(), req.periodEnd()))")
                .contains("throw new IllegalStateException(overlap)").contains("run.setNotes(req.notes())");
        assertThat(create.indexOf("overlapProblem(") < create.indexOf("payRunRepo.save(run)")).isTrue();
        assertThat(create.contains("java.lang.reflect")).isFalse();
        String repo = read("domain/repository/HrPayRunRepository.java");
        String q = between(repo, "SELECT COUNT(r) FROM HrPayRun r WHERE r.tenantId = :#{#tenantId.value} AND r.status <> 'CANCELLED'", "long countOverlapping(");
        assertThat(q).contains("r.periodStart <= :periodEnd AND r.periodEnd >= :periodStart");
    }

    @Test
    void nonMonthlyStaffStopTheCalculationBeforeAnyPayslipIsMade() throws IOException {
        String svc = read("application/internal/PayrollService.java");
        String process = between(svc, "public PayRunResponse processPayRun(", "public List<String> getRunWarnings(");
        assertThat(process).contains("PayRunSafetyRules.nonMonthlyProblem(").contains("!PayRunSafetyRules.isMonthly(e.getPayFrequency())")
                .contains("throw new IllegalStateException(notMonthly)");
        int refuse = process.indexOf("throw new IllegalStateException(notMonthly)");
        assertThat(refuse < process.indexOf("HrPayslip.create(")).isTrue();
        assertThat(refuse > process.indexOf("No active employees found")).isTrue();
    }

    @Test
    void aPartMonthTakesPensionAndMedicalForTheDaysEmployedOnly() throws IOException {
        String svc = read("application/internal/PayrollService.java");
        assertThat(svc).contains("PayPeriodRules.employedShare(emp.getPensionContribution(), pay)")
                .contains("PayPeriodRules.employedShare(emp.getMedicalAidContribution(), pay)")
                .contains("benefit.other(), bonus, backPay, noticePay, medicalAid)");
        assertThat(svc.contains("new PayrollEngine.Period(pay.paid(), travel, emp.getPensionContribution()")).isFalse();
        String eng = read("application/internal/PayrollEngine.java");
        assertThat(count(eng, "period.medicalAidOr(employee.getMedicalAidContribution())")).isEqualTo(2);
        assertThat(eng.contains("employee.getMedicalAidContribution(), employee.getDateOfBirth()")).isFalse();
    }

    @Test
    void thePointsToCheckAreKeptPerRunAndShownToReviewersOnly() throws IOException {
        String svc = read("application/internal/PayrollService.java");
        assertThat(svc).contains("if (warningStore != null) warningStore.replace(tenantId, run.getId(), warnings);");
        String get = between(svc, "public List<String> getRunWarnings(", "private static boolean nonZero(");
        assertThat(get).contains("payRunRepo.findByTenantAndId(tenantId, payRunId)").contains("warningStore.list(tenantId, payRunId)");
        String store = read("application/internal/PayRunWarningStore.java");
        assertThat(count(store, "tenant_id = ?")).isEqualTo(2);
        assertThat(store).contains("DELETE FROM hr_pay_run_warnings WHERE tenant_id = ? AND pay_run_id = ?").contains("ORDER BY position");
        String c = read("api/HrController.java");
        int g = c.indexOf("\"/pay-runs/{id}/warnings\"");
        assertThat(g).isGreaterThan(0);
        assertThat(c.substring(g, g + 420)).contains("PayrollAccess).canReview(authentication)").contains("payrollService.getRunWarnings(");
    }

    @Test
    void theMigrationGuardsOverlapWithoutBreakingOldData() throws IOException {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1450__hr_pay_run_safety.sql"));
        assertThat(m).contains("r.tenant_id = NEW.tenant_id").contains("r.id <> NEW.id").contains("r.status <> 'CANCELLED'")
                .contains("r.period_start <= NEW.period_end AND r.period_end >= NEW.period_start").contains("ERRCODE = '23P01'")
                .contains("BEFORE INSERT ON hr_pay_runs").contains("BEFORE UPDATE ON hr_pay_runs")
                .contains("OLD.period_start IS DISTINCT FROM NEW.period_start").contains("OLD.status = 'CANCELLED' AND NEW.status <> 'CANCELLED'")
                .contains("DROP TRIGGER IF EXISTS").contains("CREATE TABLE IF NOT EXISTS hr_pay_run_warnings")
                .contains("REFERENCES hr_pay_runs(id) ON DELETE CASCADE").contains("CREATE INDEX IF NOT EXISTS");
        assertThat(m.contains("EXCLUDE")).isFalse();
        assertThat(m.contains("ADD CONSTRAINT")).isFalse();
    }
}
