package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Agreed deductions are wired into the pay run, the payslip, the rights and the records (audit 3.5). */
class DeductionWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void thePayRunTakesThemAfterRecoveriesAndKeepsWhatItTook() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        int rec = s.indexOf("slip.recover(recovered)"), plan = s.indexOf("DeductionRules.plan(dueNow, slip.getNetPay())"), save = s.indexOf("payslipRepo.save(slip);", plan);
        assertThat(rec > 0 && plan > rec && save > plan).isTrue();
        assertThat(s.contains("slip.deductAgreed(agreedTotal)")).isTrue();
        assertThat(s.contains("deductions.record(tenantId, run.getId(), emp.getId(), takes)")).isTrue();
        assertThat(s.contains("deductions.dueFor(tenantId, run.getId(), run.getPeriodEnd())")).isTrue();
        assertThat(s.contains("Autowired(required = false)\n    DeductionService deductions;")).isTrue();
    }

    @Test
    void takingThemClearsWhatTheRunTookBeforeSoRecalculationIsRepeatable() throws IOException {
        String s = read(MAIN + "application/internal/DeductionService.java");
        int del = s.indexOf("DELETE FROM hr_deduction_takes WHERE tenant_id = ? AND pay_run_id = ?"), q = s.indexOf("SELECT d.id, d.employee_id");
        assertThat(del > 0 && q > del).isTrue();
        // both the list's balance and the pay run's balance leave out runs that are still drafts, being calculated, or cancelled
        assertThat(s.split("r\\.status NOT IN \\('DRAFT','PROCESSING','CANCELLED'\\)", -1).length - 1).isEqualTo(2);
        assertThat(s.contains("d.status = 'ACTIVE' AND d.start_date <= ?")).isTrue();
    }

    @Test
    void theyChangeNeitherTaxNorEarnings() throws IOException {
        String s = read(MAIN + "domain/model/HrPayslip.java");
        int m = s.indexOf("public void deductAgreed"), end = s.indexOf("}\n", s.indexOf("this.netPay = netPay.subtract(amount);", m));
        String body = s.substring(m, end);
        assertThat(body.contains("agreedDeductions") && body.contains("otherDeductions") && body.contains("totalDeductions") && body.contains("netPay")).isTrue();
        assertThat(body.contains("payeAmount") || body.contains("totalEarnings") || body.contains("uif") || body.contains("sdl")).isFalse();
    }

    @Test
    void thePayslipNamesThemAndNoLongerCallsThemOverpaymentRecovery() throws IOException {
        String s = read(MAIN + "application/internal/PayslipPdfGenerator.java");
        assertThat(s.contains("\"Agreed deductions\"")).isTrue();
        assertThat(s.contains("z(p.getOtherDeductions()).subtract(agreed)")).isTrue();
    }

    @Test
    void readingIsForReviewersAndWritingForPreparers() throws IOException {
        String c = read(MAIN + "api/DeductionController.java");
        assertThat(c.contains("READ = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)\"")).isTrue();
        assertThat(c.contains("WRITE = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)\"")).isTrue();
        for (String m : new String[]{"@PostMapping(\"/employees/{employeeId}/deductions\")", "@PostMapping(\"/deductions/{id}/pause\")", "@PostMapping(\"/deductions/{id}/resume\")",
                "@PostMapping(\"/deductions/{id}/cancel\")", "@PostMapping(\"/deductions/{id}/instalment\")", "@PostMapping(value = \"/deductions/{id}/files\"", "@PostMapping(\"/deductions/{id}/files/{evidenceId}/remove\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(WRITE)")).as(m).isTrue();
        }
        for (String m : new String[]{"@GetMapping(\"/deductions\")", "@GetMapping(\"/deductions/{id}\")", "@GetMapping(\"/deductions/{id}/files\")", "@GetMapping(\"/deductions/{id}/files/{evidenceId}/download\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(READ)")).as(m).isTrue();
        }
    }

    @Test
    void everyStepIsKeptAndTheHistoryCannotBeEdited() throws IOException {
        String s = read(MAIN + "application/internal/DeductionService.java");
        for (String e : new String[]{"\"ENTERED\"", "\"CHANGED\"", "\"FILE_ADDED\"", "\"FILE_REMOVED\"", "\"PAUSED\"", "\"CANCELLED\"", "\"RESUMED\""}) assertThat(s.contains(e)).as(e).isTrue();
        assertThat(s.contains("DELETE FROM hr_deductions ")).isFalse();
        String sql = read("src/main/resources/db/migration/V1459__hr_agreed_deductions.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_deduction_events")).isTrue();
        assertThat(sql.contains("consent_ref  VARCHAR(300)   NOT NULL")).isTrue();
    }

    @Test
    void nobodyEntersOneForThemselvesAndTheClockIsSouthAfrican() throws IOException {
        String s = read(MAIN + "application/internal/DeductionService.java");
        assertThat(s.contains("actor.equals(emp.get(0)[0])")).isTrue();
        assertThat(s.contains("BusinessTime.sastToday()")).isTrue();
        assertThat(s.contains("LocalDate.now()")).isFalse();
    }
}
