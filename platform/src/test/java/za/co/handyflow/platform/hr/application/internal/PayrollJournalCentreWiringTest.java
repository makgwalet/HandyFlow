package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The journal split by cost centre is wired to the cost centre kept with the run, and only configurers set accounts (audit 3.13). */
class PayrollJournalCentreWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void thePreviewUsesTheCostCentreKeptWithTheRunAndOnlyMappedOnes() throws IOException {
        String s = read(MAIN + "application/internal/PayrollJournalService.java");
        assertThat(s.contains("chart == null ? null : chart::contains, centres(tenantId, runId))")).isTrue();
        assertThat(s.contains("JOIN hr_run_cost_centre c ON c.tenant_id = p.tenant_id AND c.pay_run_id = p.pay_run_id AND c.employee_id = p.employee_id")).isTrue();
        assertThat(s.contains("                  JOIN hr_gl_cost_centre_accounts m ON m.tenant_id = c.tenant_id AND m.cost_centre_id = c.cost_centre_id")).isTrue(); // an inner join: unmapped centres stay in the company lines
        assertThat(s.contains("COALESCE(SUM(p.total_earnings),0), COALESCE(SUM(p.uif_employer + p.sdl_amount),0)")).isTrue();
        assertThat(s.contains("postOnce(tenantId, PostingKeys.of(\"hr\", \"pay-run-finalised\", runId)")).isTrue(); // still once per run
    }

    @Test
    void changesAreKeptWithAReasonAndTheHistoryIsLocked() throws IOException {
        String s = read(MAIN + "application/internal/PayrollJournalService.java");
        assertThat(s.contains("INSERT INTO hr_gl_cost_centre_accounts_history")).isTrue();
        assertThat(s.split("PayrollJournalRules.reasonProblem\\(req.reason\\(\\)\\)", -1).length - 1 == 2).isTrue(); // company settings and cost centre accounts both need a reason
        assertThat(s.split("if \\(why != null\\) throw new IllegalArgumentException\\(why\\);", -1).length - 1 == 2).isTrue(); // and a missing reason is refused in both
        assertThat(s.contains("That cost centre was not found.")).isTrue();
        String sql = read("src/main/resources/db/migration/V1462__hr_journal_cost_centres.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_gl_cost_centre_accounts_history")).isTrue();
    }

    @Test
    void readingIsForPayrollReadersAndSettingForConfigurers() throws IOException {
        String c = read(MAIN + "api/PayrollJournalController.java");
        int g = c.indexOf("@GetMapping(\"/cost-centres\")"), p = c.indexOf("@PutMapping(\"/cost-centres/{costCentreId}\")");
        assertThat(g > 0 && c.substring(g, c.indexOf("public", g)).contains("canRead(authentication)")).isTrue();
        assertThat(p > 0 && c.substring(p, c.indexOf("public", p)).contains("canConfigure(authentication)")).isTrue();
    }
}
