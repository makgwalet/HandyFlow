package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Cost centres and pay groups are wired into the pay run, and only configurers change them (audit 3.13). */
class CostingWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void aGroupRunPaysOnlyItsMembersAndKeepsEachCostCentre() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        assertThat(s.contains("costing.membersLimit(tenantId, run.getId())")).isTrue();
        assertThat(s.contains("employees.removeIf(e -> !groupMembers.contains(e.getId()))")).isTrue();
        assertThat(s.contains("costing.snapshot(tenantId, run.getId(), employees.stream().map(HrEmployee::getId).toList())")).isTrue();
        assertThat(s.indexOf("costing.snapshot(") > s.indexOf("employees.removeIf(e -> !groupMembers")).isTrue();
        assertThat(s.contains("costing.limitRun(tenantId, run.getId(), req.payGroupId())")).isTrue();
        assertThat(s.contains("costing.overlapping(tenantId, req.periodStart(), req.periodEnd(), req.payGroupId())")).isTrue();
        assertThat(s.contains("payRunRepo.countOverlapping(tenantId, req.periodStart(), req.periodEnd())")).isTrue(); // as before when there is no costing service
        assertThat(s.contains("CostingService costing;")).isTrue();
    }

    @Test
    void theOverlapQueryMirrorsTheClashRule() throws IOException {
        String s = read(MAIN + "application/internal/CostingService.java");
        assertThat(s.contains("r.status <> 'CANCELLED' AND r.period_start <= ? AND r.period_end >= ?")).isTrue();
        assertThat(s.contains("s.pay_group_id IS NULL OR ?::uuid IS NULL OR s.pay_group_id = ?::uuid")).isTrue();
        assertThat(s.contains("DELETE FROM hr_cost_centres") || s.contains("DELETE FROM hr_pay_groups")).isFalse(); // switched off, never deleted
        assertThat(s.contains("Nothing has changed.")).isTrue();
    }

    @Test
    void readingIsForPayrollReadersAndEverythingElseForConfigurers() throws IOException {
        String c = read(MAIN + "api/CostingController.java");
        assertThat(c.contains("READ = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canRead(authentication)\"")).isTrue();
        assertThat(c.contains("CONFIGURE = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canConfigure(authentication)\"")).isTrue();
        for (String m : new String[]{"@PostMapping(\"/cost-centres\")", "@PutMapping(\"/cost-centres/{id}/active\")", "@PostMapping(\"/pay-groups\")",
                "@PutMapping(\"/pay-groups/{id}/active\")", "@PutMapping(\"/employees/{employeeId}\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(CONFIGURE)")).as(m).isTrue();
        }
        for (String m : new String[]{"@GetMapping\n", "@GetMapping(\"/pay-runs/{payRunId}/report\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(READ)")).as(m).isTrue();
        }
    }

    @Test
    void theHistoryIsLockedAndNothingForcesAGroup() throws IOException {
        String sql = read("src/main/resources/db/migration/V1461__hr_cost_centres_pay_groups.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_employee_assignment_history")).isTrue();
        assertThat(sql.contains("CREATE UNIQUE INDEX IF NOT EXISTS uq_hr_cost_centres_code ON hr_cost_centres (tenant_id, lower(code))")).isTrue();
        assertThat(sql.contains("ALTER TABLE hr_payslips") || sql.contains("ALTER TABLE hr_pay_runs")).isFalse(); // side tables only
        assertThat(read(MAIN + "dto/CreatePayRunRequest.java").contains("this(periodStart, periodEnd, payDate, notes, null)")).isTrue();
    }
}
