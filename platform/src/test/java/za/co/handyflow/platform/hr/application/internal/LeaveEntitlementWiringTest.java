package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Leave entitlements change nothing until someone sets a figure (audit 3.6). */
class LeaveEntitlementWiringTest {

    private static String src(String p) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + p)); }

    @Test
    void theDatabaseStartsWithNoFiguresAndTheScheduleSwitchOff() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1455__hr_leave_entitlements.sql"));
        assertThat(sql.contains("count_by_schedule  BOOLEAN       NOT NULL DEFAULT FALSE")).isTrue();
        assertThat(sql.contains("annual_days        NUMERIC(5,2)  CHECK (annual_days IS NULL OR (annual_days > 0 AND annual_days <= 60))")).isTrue();
        assertThat(sql.contains("RAISE EXCEPTION 'The leave entitlement history cannot be changed or deleted.'")).isTrue();
    }

    @Test
    void accrualUsesTheFiguresInForce() throws IOException {
        String s = src("application/internal/LeaveService.java");
        assertThat(s.contains("LeaveRules.annualEarned(start, ledgerStart, y, upTo, fig.annual())")).isTrue();
        assertThat(s.contains("LeaveRules.familyEarned(start, y, upTo, fig.family())")).isTrue();
        assertThat(s.contains("LeaveRules.sickEarned(start, asOf, fig.sick())")).isTrue();
        assertThat(s.contains("figuresFor(tenantId, emp.getId()).annual()")).isTrue();
    }

    @Test
    void theServiceIsOptionalSoOlderConstructionsKeepTheStandardRules() throws IOException {
        String s = src("application/internal/LeaveService.java");
        assertThat(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private LeaveEntitlementService entitlements;")).isTrue();
        assertThat(s.contains("entitlements == null ? za.co.handyflow.platform.hr.domain.model.LeaveEntitlementRules.resolve(null, null)")).isTrue();
        assertThat(s.contains("entitlements == null ? null : entitlements.workDays(tenantId, employeeId)")).isTrue();
    }

    @Test
    void scheduleCountingNeedsTheSwitchAndAnAssignedSchedule() throws IOException {
        String s = src("application/internal/LeaveEntitlementService.java");
        assertThat(s.indexOf("if (!countBySchedule(tenantId)) return null;") > 0).isTrue();
        assertThat(s.contains("hr_employee_schedules a JOIN hr_work_schedules s")).isTrue();
        assertThat(s.contains("if (l.isEmpty() || l.get(0) == null) return null;")).isTrue();
    }

    @Test
    void onlyHrManagersChangeFiguresAndEveryChangeIsRecorded() throws IOException {
        String c = src("api/LeaveEntitlementController.java");
        assertThat(c.split("@PreAuthorize\\(\"hasAuthority\\('HR_MANAGE'\\)\"\\)", -1).length - 1 == 2).isTrue();
        assertThat(c.contains("@PreAuthorize(\"hasAnyAuthority('HR_MANAGE','HR_READ')\")")).isTrue();
        String s = src("application/internal/LeaveEntitlementService.java");
        assertThat(s.contains("history(tenantId, null, \"COMPANY\"")).isTrue();
        assertThat(s.contains("history(tenantId, employeeId, \"EMPLOYEE\"")).isTrue();
        assertThat(s.contains("check(f, reason, actor);")).isTrue();
    }
}
