package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Cancelling leave: the rule is used, the line manager is the person the employee reports to, and the employee is told in the app only. */
class LeaveCancelWiringTest {
    private static String src(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test void theServiceUsesTheRuleAndWorksOutTheLineManagerFromTheEmployeesManager() throws Exception {
        String s = src("hr/application/internal/LeaveService.java");
        String m = s.substring(s.indexOf("public LeaveRequestResponse cancel("), s.indexOf("private void tellEmployeeTheirManagerCancelled"));
        assertThat(count(m, "LeaveCancelRules.problem(") == 2).isTrue();
        assertThat(m.contains("boolean manager = !owner && actorEmp.isPresent()")).isTrue();
        assertThat(m.contains("actorEmp.get().getId().equals(t.getManagerId())")).isTrue();
        assertThat(m.contains("employeeRepo.findActiveById(tenantId, req.getEmployeeId())")).isTrue();
        assertThat(m.contains("LeaveCancelRules.reasonRequired(req.getStartDate(), today)")).isTrue();
        assertThat(m.contains("if (manager) tellEmployeeTheirManagerCancelled(tenantId, req, actorEmp.get(), reason);")).isTrue();
        assertThat(m.contains("if (actor == null) throw new AccessDeniedException")).isTrue();
        assertThat(m.contains("BusinessTime.sastToday()")).isTrue();
    }

    @Test void theNoticeIsInTheAppOnlyAndGoesToTheEmployeesOwnUser() throws Exception {
        String s = src("hr/application/internal/LeaveService.java");
        String n = s.substring(s.indexOf("private void tellEmployeeTheirManagerCancelled"), s.indexOf("What happened to an employee's leave when employment ended"));
        assertThat(n.contains("filter(e -> e.getUserId() != null)")).isTrue();
        assertThat(n.contains("Recipient.user(emp.getUserId(), emp.getFullName(), null, null)")).isTrue();
        assertThat(n.contains("NotificationType.LEAVE_REQUEST_CANCELLED")).isTrue();
        assertThat(n.contains("LeaveCancelRules.notice(")).isTrue();
        String t = src("notifications/domain/model/NotificationType.java");
        assertThat(t.contains("LEAVE_REQUEST_CANCELLED(INFO, Set.of(IN_APP)),")).isTrue();
        assertThat(t.contains("LEAVE_REQUEST_CANCELLED(INFO, Set.of(IN_APP, EMAIL))")).isFalse();
    }

    @Test void aLineManagerReachesTheCancelEndpointButTheServiceStillChecksThisRequestsEmployee() throws Exception {
        String c = src("hr/api/HrController.java");
        int at = c.indexOf("@PostMapping(\"/leave-requests/{id}/cancel\")");
        assertThat(at).isGreaterThan(-1);
        String block = c.substring(at, c.indexOf("public ResponseEntity", at));
        assertThat(block.contains("hasAnyAuthority('LEAVE_APPROVE','HR_MANAGE','LEAVE_ADJUST') or @hrManagerAccess.isManager(authentication)")).isTrue();
        assertThat(block.contains("isAuthenticated()")).isFalse();
        String m = src("hr/application/internal/LeaveService.java");
        m = m.substring(m.indexOf("public LeaveRequestResponse cancel("), m.indexOf("private void tellEmployeeTheirManagerCancelled"));
        assertThat(m.indexOf("LeaveCancelRules.problem(") < m.indexOf("req.cancel(actor, reason)")).isTrue();
    }
}
