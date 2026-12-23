package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.PayslipNoteRules;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class PayslipNoteTest {
    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + rel)); }

    @Test void aNoteNeedsFewWordsAndHasAnUpperLimit() {
        assertThat(PayslipNoteRules.problem(null) != null).isTrue();
        assertThat(PayslipNoteRules.problem("abcd") != null).isTrue();
        assertThat(PayslipNoteRules.problem("   abcd  ") != null).isTrue();
        assertThat(PayslipNoteRules.problem("abcde") == null).isTrue();
        assertThat(PayslipNoteRules.problem("x".repeat(300)) == null).isTrue();
        assertThat(PayslipNoteRules.problem("x".repeat(301)) != null).isTrue();
    }
    @Test void anIdentityNumberIsRefused() {
        assertThat(PayslipNoteRules.problem("Your ID 8001015009087 is wrong") != null).isTrue();
        assertThat(PayslipNoteRules.problem("Your ID 800101 5009 087 is wrong") != null).isTrue();
        assertThat(PayslipNoteRules.problem("Employee number 1234 and 5678") == null).isTrue();
        assertThat(PayslipNoteRules.looksLikeIdNumber("123456789012")).isFalse();
    }
    @Test void aCancelledRunTakesNoNoteAndOnlyIssuedRunsShowThem() {
        assertThat(PayslipNoteRules.runProblem("CANCELLED") != null).isTrue();
        assertThat(PayslipNoteRules.runProblem("DRAFT") == null).isTrue();
        assertThat(PayslipNoteRules.runProblem("FINALISED") == null).isTrue();
        assertThat(PayslipNoteRules.visibleToEmployee("FINALISED")).isTrue();
        assertThat(PayslipNoteRules.visibleToEmployee("COMPLETED")).isTrue();
        assertThat(PayslipNoteRules.visibleToEmployee("APPROVED")).isFalse();
        assertThat(PayslipNoteRules.visibleToEmployee("PREPARED")).isFalse();
        assertThat(PayslipNoteRules.visibleToEmployee("DRAFT")).isFalse();
        assertThat(PayslipNoteRules.visibleToEmployee("CANCELLED")).isFalse();
    }

    @Test void theServiceChecksRulesPayslipCompanyAndWithdrawsOnlyOpenNotes() throws Exception {
        String s = src("hr/application/internal/PayslipNoteService.java");
        String add = s.substring(s.indexOf("public Note add("), s.indexOf("public List<Note> forRun"));
        assertThat(add.contains("PayslipNoteRules.runProblem(status)") && add.contains("PayslipNoteRules.problem(note)")).isTrue();
        assertThat(add.contains("FROM hr_payslips WHERE tenant_id = ? AND pay_run_id = ? AND employee_id = ?")).isTrue();
        assertThat(add.contains("actor == null")).isTrue();
        assertThat(add.indexOf("PayslipNoteRules.problem(note)") < add.indexOf("INSERT INTO hr_payslip_notes")).isTrue();
        assertThat(s.contains("WHERE tenant_id = ? AND id = ? AND withdrawn_at IS NULL")).isTrue();
        String own = s.substring(s.indexOf("public List<OwnNote> ownNotes"), s.indexOf("private String runStatus"));
        assertThat(own.contains("PayslipNoteRules.visibleToEmployee(")).isTrue();
        assertThat(own.contains("AND employee_id = ? AND withdrawn_at IS NULL")).isTrue();
        assertThat(s.contains("hr_pay_run_warnings")).isFalse();
    }
    @Test void theOwnNotesEndpointShowsOnlyTheOwnIssuedPayslip() throws Exception {
        String c = src("hr/api/HrSelfServiceController.java");
        String m = c.substring(c.indexOf("payslipNotes(@PathVariable"), c.indexOf("payslipPdf("));
        assertThat(m.contains("self.payslipForPdf(tenantId, user(principal), id)")).isTrue();
        assertThat(m.contains("ownNotes(tenantId, src.run().getId(), src.employee().getId())")).isTrue();
        assertThat(m.contains("\"Cache-Control\", \"no-store\"")).isTrue();
    }
    @Test void staffEndpointsNeedPayrollRights() throws Exception {
        String c = src("hr/api/PayslipNoteController.java");
        assertThat(c.contains("canReview(authentication)")).isTrue();
        assertThat(count(c, "canPrepare(authentication)") == 2).isTrue();
        assertThat(c.contains("isAuthenticated()")).isFalse();
        assertThat(c.contains("hr_pay_run_warnings") || c.contains("PayRunWarningStore")).isFalse();
    }
    @Test void theMigrationLocksNotesAndKeepsNoIdentityData() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1472__hr_payslip_notes.sql"));
        assertThat(sql.contains("BEFORE UPDATE OR DELETE") && sql.contains("23514") && sql.contains("withdrawn_at")).isTrue();
        assertThat(sql.toLowerCase().contains("id_number")).isFalse();
    }
    private static int count(String s, String w) { int n = 0, i = 0; while ((i = s.indexOf(w, i)) >= 0) { n++; i += w.length(); } return n; }
}
