package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The payroll journal is off by default, posts only finalised runs once, and is guarded by the right rights (audit 3.4). */
class PayrollJournalWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void itIsOffByDefaultAndNothingIsMappedForTheCompany() throws IOException {
        String sql = read("src/main/resources/db/migration/V1458__hr_payroll_journal.sql");
        assertThat(sql.contains("enabled              BOOLEAN      NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(sql.contains("DEFAULT '")).isFalse(); // no account code is pre-filled
    }

    @Test
    void onlyAFinalisedRunIsPostedAndOnlyOnce() throws IOException {
        String s = read(MAIN + "application/internal/PayrollJournalService.java");
        assertThat(s.contains("PayRunWorkflowRules.FINALISED.equals(run.status())")).isTrue();
        assertThat(s.contains("accounting.postOnce(tenantId, PostingKeys.of(\"hr\", \"pay-run-finalised\", runId)")).isTrue();
        assertThat(s.contains("if (p.posted()) return p;")).isTrue();
        assertThat(s.contains("seams.skip(tenantId, \"accounting\"")).isTrue();
        assertThat(s.contains("if (!s.enabled()) return")).isTrue();
    }

    @Test
    void settingsNeedConfigureAndPostingNeedsFinalise() throws IOException {
        String c = read(MAIN + "api/PayrollJournalController.java");
        int put = c.indexOf("@PutMapping(\"/settings\")"), post = c.indexOf("@PostMapping");
        assertThat(c.substring(put, c.indexOf("public", put)).contains("canConfigure(authentication)")).isTrue();
        assertThat(c.substring(post, c.indexOf("public", post)).contains("canFinalise(authentication)")).isTrue();
        assertThat(c.substring(0, put).contains("canRead(authentication)")).isTrue();
    }

    @Test
    void everySettingsChangeIsKeptAndTheRecordsCannotBeEdited() throws IOException {
        String s = read(MAIN + "application/internal/PayrollJournalService.java");
        assertThat(s.contains("INSERT INTO hr_gl_settings_history")).isTrue();
        assertThat(s.contains("PayrollJournalRules.reasonProblem(req.reason())")).isTrue();
        String sql = read("src/main/resources/db/migration/V1458__hr_payroll_journal.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_gl_settings_history")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_gl_posting")).isTrue();
    }

    @Test
    void theHrModuleMayUseAccountingAndNothingEditsAPayRun() throws IOException {
        assertThat(read(MAIN + "package-info.java").contains("\"accounting\", \"accounting::*\"")).isTrue();
        String s = read(MAIN + "application/internal/PayrollJournalService.java");
        assertThat(s.contains("UPDATE hr_pay_runs") || s.contains("UPDATE hr_payslips") || s.contains("DELETE FROM hr_pay")).isFalse();
    }
}
