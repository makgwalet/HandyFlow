package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.tasks.domain.rules.TasksPlanLimitRules.Mode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The Tasks plan limit and the employee link (0959): the rules, and how the source is wired. */
class TasksEmployeePlanLimitTest {

    @Test void modeDefaultsToOffAndOnlyKnownValuesParse() {
        assertThat(TasksPlanLimitRules.parse(null) == Mode.OFF).isTrue();
        assertThat(TasksPlanLimitRules.parse("  ") == Mode.OFF).isTrue();
        assertThat(TasksPlanLimitRules.parse("monitor") == Mode.MONITOR).isTrue();
        assertThat(TasksPlanLimitRules.parse("ENFORCE") == Mode.ENFORCE).isTrue();
        boolean threw = false;
        try { TasksPlanLimitRules.parse("BLOCK"); } catch (IllegalArgumentException e) { threw = true; }
        assertThat(threw).isTrue();
    }

    @Test void statusFollowsTheUsualEightyPercentBands() {
        assertThat(TasksPlanLimitRules.status(50, null)).isEqualTo("NO_LIMIT");
        assertThat(TasksPlanLimitRules.status(7, 10)).isEqualTo("OK");
        assertThat(TasksPlanLimitRules.status(8, 10)).isEqualTo("NEAR");
        assertThat(TasksPlanLimitRules.status(10, 10)).isEqualTo("AT_LIMIT");
        assertThat(TasksPlanLimitRules.status(11, 10)).isEqualTo("OVER");
    }

    @Test void onlyEnforceAtTheLimitForANewPersonRefuses() {
        assertThat(TasksPlanLimitRules.refusal(Mode.ENFORCE, false, 10, 10) != null).isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.ENFORCE, false, 11, 10) != null).isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.ENFORCE, false, 9, 10) == null).isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.ENFORCE, true, 10, 10) == null).as("someone already counted").isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.ENFORCE, false, 10, null) == null).as("no limit").isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.MONITOR, false, 99, 10) == null).isTrue();
        assertThat(TasksPlanLimitRules.refusal(Mode.OFF, false, 99, 10) == null).isTrue();
    }

    @Test void aLimitMustBeOneOrMoreOrEmpty() {
        assertThat(TasksPlanLimitRules.limitProblem(null) == null).isTrue();
        assertThat(TasksPlanLimitRules.limitProblem(1) == null).isTrue();
        assertThat(TasksPlanLimitRules.limitProblem(0) != null).isTrue();
        assertThat(TasksPlanLimitRules.limitProblem(-3) != null).isTrue();
    }

    @Test void onlyEmployedPeopleInTheCompanyCanBeLinked() {
        assertThat(TasksEmployeeRules.problem("ACTIVE", false) == null).isTrue();
        assertThat(TasksEmployeeRules.problem("ON_LEAVE", false) == null).isTrue();
        assertThat(TasksEmployeeRules.problem("SUSPENDED", false) != null).isTrue();
        assertThat(TasksEmployeeRules.problem("TERMINATED", false) != null).isTrue();
        assertThat(TasksEmployeeRules.problem(null, false) != null).isTrue();
        assertThat(TasksEmployeeRules.problem("ACTIVE", true) != null).isTrue();
    }

    // ── wiring (reads the source, comments stripped) ──
    private static final String BASE = "src/main/java/za/co/handyflow/platform/tasks/";
    private static String code(String f) throws IOException {
        return Files.readString(Path.of(BASE + f)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test void theLimitIsSetOnlyByAPlatformAdministratorAndNoNumberIsBuiltIn() throws IOException {
        String c = code("api/TasksEmployeePlanController.java");
        int put = c.indexOf("@PutMapping(\"/api/v1/admin/tasks/tenants/{tenantId}/plan-limit\")");
        assertThat(put > 0).isTrue();
        assertThat(c.substring(put, put + 120).contains("hasAuthority('ADMIN_PLAN_MANAGE')")).isTrue();
        assertThat(c.contains("@GetMapping(\"/api/v1/tasks/plan-limit\")")).isTrue();
        String s = code("application/internal/TasksPlanLimitService.java");
        assertThat(s.matches("(?s).*[=(,]\\s*[0-9]{2,}\\s*[,)].*")).as("no number literal for a limit").isFalse();
        assertThat(s.contains("tenant_id = ?")).isTrue();
        assertThat(s.contains("TASKS_PLAN_LIMIT_SET")).isTrue();
    }

    @Test void theAssignChecksRunOnCreateAndOnAChangedAssigneeOnly() throws IOException {
        String s = code("application/internal/TasksService.java");
        assertThat(s.contains("if (planLimits != null) planLimits.checkAssign(tenantId, req.assigneeId());")).isTrue();
        assertThat(s.contains("!req.assigneeId().equals(task.getAssigneeId())) planLimits.checkAssign(")).isTrue();
        assertThat(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)")).isTrue();
        String p = code("application/internal/TasksPlanLimitService.java");
        assertThat(p.contains("mode != TasksPlanLimitRules.Mode.ENFORCE || s.userLimit() == null) return;")).isTrue();
        assertThat(p.split(java.util.regex.Pattern.quote("t.status NOT IN ('DONE','CANCELLED')"), -1).length - 1).as("both counts skip finished tasks").isEqualTo(2);
        assertThat(p.contains("u.status = 'ACTIVE'")).isTrue();
    }

    @Test void theEmployeeLinkIsCheckedInTheCompanyAuditedAndNeverDeletesAnything() throws IOException {
        String s = code("application/internal/TasksEmployeeService.java");
        assertThat(s.contains("FROM hr_employees WHERE id = ? AND tenant_id = ?")).isTrue();
        assertThat(s.contains("TasksEmployeeRules.problem(")).isTrue();
        assertThat(s.contains("TASK_EMPLOYEE_LINK_SET")).isTrue();
        assertThat(s.contains("DELETE")).isFalse();
        assertThat(s.contains("UPDATE tasks SET employee_id = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?")).isTrue();
        assertThat(s.contains("status NOT IN ('DONE','CANCELLED')")).isTrue();
        String c = code("api/TasksEmployeePlanController.java");
        assertThat(c.contains("hasAnyAuthority('TASKS_MANAGE','TASKS_ADMIN')")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1485__tasks_employee_link_and_plan_limit.sql"));
        assertThat(m.contains("CHECK (enforcement IN ('OFF','MONITOR','ENFORCE'))")).isTrue();
        assertThat(m.contains("DEFAULT 'OFF'")).isTrue();
        assertThat(m.contains("ADD COLUMN IF NOT EXISTS employee_id UUID;")).isTrue();
        assertThat(m.contains("REFERENCES hr_employees")).isFalse();
    }
}
