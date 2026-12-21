package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Source checks for the payslip read rule and the "roles that no longer reach HR" report. */
class HrPermissionsWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String file) throws IOException { return Files.readString(HR.resolve(file)); }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        assertThat(a >= 0).as("missing: " + from).isTrue();
        int b = text.indexOf(to, a + from.length());
        return text.substring(a, b < 0 ? text.length() : b);
    }

    @Test
    void theListOfPayslipsIsLimitedToIssuedOnesForAnyoneButStaff() throws IOException {
        String c = read("api/HrController.java");
        String m = between(c, "public ResponseEntity<ApiResponse<List<PayslipResponse>>> getEmployeePayslips(", "// ──");
        assertThat(m.contains("HrAccess.staffMayReadPayslips(HrAccess.held(authentication), BusinessTime.sastToday())")).isTrue();
        assertThat(m.contains("if (!staff && !isOwnEmployee(tenantId, principal, id))")).isTrue();
        assertThat(m.contains("throw new org.springframework.security.access.AccessDeniedException")).isTrue();
        assertThat(m.contains("getEmployeePayslips(tenantId, id, !staff)")).isTrue();
    }

    @Test
    void thePayslipPdfIsCheckedAgainstTheEmployeeAndTheRunStatus() throws IOException {
        String c = read("api/HrController.java");
        String m = between(c, "public ResponseEntity<byte[]> downloadPayslip(", "String[] tenantDetails");
        assertThat(m.contains("HrAccess.mayReadPayslip(HrAccess.held(authentication), isOwnEmployee(tenantId, principal, emp.getId()),")).isTrue();
        assertThat(m.contains("PayRunWorkflowRules.isIssued(run.getStatus())")).isTrue();
        // Someone who may not read it is told it does not exist, so ids cannot be probed.
        assertThat(m.contains("if (!HrAccess.mayReadPayslip(") && m.contains("throw new ResourceNotFoundException(\"Payslip\", id.toString())")).isTrue();
        assertThat(m.indexOf("HrAccess.mayReadPayslip(") < m.length()).isTrue();
    }

    @Test
    void ownershipComesFromTheLoginLinkedToTheEmployee() throws IOException {
        String c = read("api/HrController.java");
        String m = between(c, "private boolean isOwnEmployee(", "private UUID resolveUserId");
        assertThat(m.contains("employeeRepo.findByUserId(tenantId, user)")).isTrue();
        assertThat(m.contains("e.getId().equals(employeeId)")).isTrue();
        assertThat(m.contains("user != null")).isTrue();
    }

    @Test
    void theReviewIsLiveAndOnlyForThisCompany() throws IOException {
        String s = read("application/internal/HrUserRightsReviewService.java");
        assertThat(s.contains("WHERE r.tenant_id = ?")).isTrue();
        assertThat(s.contains("p2.name IN ('USER_READ', 'USER_UPDATE')")).isTrue();
        assertThat(s.contains("HrAccess.lostFromUserRights(held.get(id))")).isTrue();
        assertThat(s.contains("if (loses.isEmpty()) continue;")).isTrue();
        assertThat(s.contains("INSERT") || s.contains("UPDATE roles") || s.contains("DELETE")).isFalse();
        assertThat(s.contains("@Transactional(readOnly = true)")).isTrue();
    }

    @Test
    void theReviewEndpointIsForHrManagersAndRoleAdmins() throws IOException {
        String c = read("api/HrController.java");
        String m = between(c, "@GetMapping(\"/access-review/user-rights\")", "public ResponseEntity");
        assertThat(m.contains("@PreAuthorize(\"hasAnyAuthority('HR_MANAGE','ROLE_MANAGE')\")")).isTrue();
    }
}
