package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Source checks for the line-manager rights and the HR role templates. */
class HrManagerAndTemplatesWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String file) throws IOException { return Files.readString(HR.resolve(file)); }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        assertThat(a >= 0).as("missing: " + from).isTrue();
        int b = text.indexOf(to, a + from.length());
        return text.substring(a, b < 0 ? text.length() : b);
    }

    @Test
    void theSixManagerEndpointsAllowALineManagerThroughTheBean() throws IOException {
        String c = read("api/HrController.java");
        String g = "or @hrManagerAccess.isManager(authentication)\")";
        for (String start : new String[] {"@GetMapping(\"/employees\")", "@GetMapping(\"/employees/{id}\")", "@GetMapping(\"/leave-requests\")",
                "@PostMapping(\"/leave-requests/{id}/approve\")", "@PostMapping(\"/leave-requests/{id}/reject\")", "@PostMapping(\"/leave-requests/{id}/cancel\")"}) {
            String m = between(c, start, "public ");
            assertThat(m.contains(g)).as(start).isTrue();
        }
        assertThat(c.split(java.util.regex.Pattern.quote("@hrManagerAccess.isManager(authentication)"), -1).length - 1).isEqualTo(6);
    }

    @Test
    void theBeanOnlyLetsInSomeoneWithPeopleReportingToThem() throws IOException {
        String s = read("application/internal/HrManagerAccess.java");
        assertThat(s.contains("@Component(\"hrManagerAccess\")")).isTrue();
        assertThat(s.contains("authentication == null || !authentication.isAuthenticated()")).isTrue();
        assertThat(s.contains("catch (IllegalArgumentException e) { return false; }")).isTrue();
        assertThat(s.contains("employeeRepo.hasDirectReports(TenantContext.getTenantIdAsObject(), user)")).isTrue();
        // One yes-or-no question to the database. Someone with no employee record is never a manager, and neither is one whose people have all left.
        String q = between(read("domain/repository/HrEmployeeRepository.java"), "/** Whether somebody who has not left reports directly", "boolean hasDirectReports(");
        assertThat(q.contains("SELECT EXISTS (")).isTrue();
        assertThat(q.contains("m.user_id = :userId AND m.deleted_at IS NULL")).isTrue();
        assertThat(q.contains("e.status <> 'TERMINATED' AND e.deleted_at IS NULL")).isTrue();
        assertThat(q.contains("e.tenant_id = m.tenant_id") && q.contains("m.tenant_id = :#{#tenantId.value}")).isTrue();
    }

    @Test
    void theEmployeeViewNarrowsALineManagerToTheirTeamAndNeverAsksAdmins() throws IOException {
        String s = read("application/internal/EmployeeViewService.java");
        String m = between(s, "private boolean teamView(", "/** Whether anyone");
        assertThat(m.contains("if (HrAccess.seesAll(held)) return false;")).isTrue();
        assertThat(m.contains("HrAccess.teamOnly(held) || isLineManager(tenantId, actorUserId)")).isTrue();
        assertThat(s.contains("employeeRepo.teamOf(tenantId, actorUserId)") && s.contains("employeeRepo.directReportsOf(tenantId, actorUserId)")).isTrue();
        assertThat(between(s, "public Page<EmployeeViewResponse> list(", "listExpiring").contains("teamView(tenantId, held, actorUserId)")).isTrue();
        assertThat(between(s, "public EmployeeViewResponse get(", "isLineManager").contains("teamView(tenantId, held, actorUserId)")).isTrue();
    }

    @Test
    void decidingLeaveIsLimitedToTheScope() throws IOException {
        String s = read("application/internal/LeaveService.java");
        String m = between(s, "private boolean checkMayDecide(", "private static boolean isReservation");
        assertThat(m.contains("scope == HrAccess.LeaveScope.TEAM && !viewService.teamOf(tenantId, actor).contains(req.getEmployeeId())")).isTrue();
        assertThat(m.contains("scope == HrAccess.LeaveScope.DIRECT_REPORTS && !viewService.directReportsOf(tenantId, actor).contains(req.getEmployeeId())")).isTrue();
        // someone cannot decide their own request just because they manage others
        assertThat(m.indexOf("You cannot decide your own leave request") < m.indexOf("LeaveScope scope")).isTrue();
    }

    @Test
    void theLeaveListIsFilteredByScope() throws IOException {
        String s = read("application/internal/LeaveService.java");
        String m = between(s, "public Page<LeaveRequestResponse> requestsFor(", "/** @param onlyEmployees");
        assertThat(m.contains("case ALL -> requests(tenantId, status, pageable, null)")).isTrue();
        assertThat(m.contains("case TEAM -> requests(tenantId, status, pageable, viewService.teamOf(tenantId, actor))")).isTrue();
        assertThat(m.contains("case DIRECT_REPORTS -> requests(tenantId, status, pageable, viewService.directReportsOf(tenantId, actor))")).isTrue();
        assertThat(s.contains("if (onlyEmployees != null && onlyEmployees.isEmpty()) return Page.empty(pageable);")).isTrue();
        assertThat(read("domain/repository/HrLeaveRequestRepository.java").contains("AND r.employeeId IN :employeeIds")).isTrue();
    }

    @Test
    void templatesAreAddedOnlyOnRequestAndGiveTheRoleToNobody() throws IOException {
        String s = read("application/internal/HrRoleTemplateService.java");
        assertThat(s.contains("SELECT COUNT(*) FROM roles WHERE tenant_id = ? AND name = ?")).isTrue();
        assertThat(s.contains("if (exists != null && exists > 0)")).isTrue();
        assertThat(s.contains("throw new IllegalStateException(\"A role called")).isTrue();
        assertThat(s.contains("user_roles")).isFalse();
        assertThat(s.contains("SELECT name FROM roles WHERE tenant_id = ?")).isTrue();
        assertThat(s.contains("INSERT INTO roles (id, tenant_id, name, description) VALUES (?, ?, ?, ?)")).isTrue();
        String c = read("api/HrRoleTemplateController.java");
        assertThat(between(c, "@GetMapping", "public ").contains("@PreAuthorize(\"hasAnyAuthority('HR_MANAGE','ROLE_MANAGE')\")")).isTrue();
        assertThat(between(c, "@PostMapping(\"/{key}/add\")", "public ").contains("@PreAuthorize(\"hasAuthority('ROLE_MANAGE')\")")).isTrue();
        // nothing adds a template by itself
        assertThat(java.nio.file.Files.readString(HR.resolve("application/internal/HrRoleTemplateService.java")).contains("@Scheduled")).isFalse();
    }
}
