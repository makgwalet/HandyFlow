package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the source to pin the points that keep My pay and My leave limited to the signed-in person. */
class SelfServiceWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");

    private static String read(String rel) throws IOException { return Files.readString(HR.resolve(rel)); }

    @Test
    @DisplayName("No self-service call takes an employee id from the address or the body")
    void noEmployeeIdFromCaller() throws IOException {
        String c = read("api/HrSelfServiceController.java");
        assertThat(c.contains("/api/v1/hr/me")).isTrue();
        assertThat(c.contains("{employeeId}")).isFalse();
        assertThat(c.contains("UUID employeeId")).isFalse();
        String body = read("dto/SelfServiceDtos.java");
        String request = body.substring(body.indexOf("record LeaveRequestBody"), body.indexOf("record CancelBody"));
        assertThat(request.contains("UUID")).isFalse();
        assertThat(request.contains("employeeId")).isFalse();
    }

    @Test
    @DisplayName("Submit and balances use the employee found from the login")
    void usesOwnEmployee() throws IOException {
        String s = read("application/internal/HrSelfService.java");
        assertThat(s.contains("leaveService.submit(tenantId, emp.getId()")).isTrue();
        assertThat(s.contains("own(tenantId, userId).getId(), year")).isTrue();
        assertThat(s.contains("getEmployeePayslips(tenantId, own(tenantId, userId).getId(), true)")).isTrue();
        assertThat(s.contains("SelfServiceRules.ownOnly(own(tenantId, userId).getId())")).isTrue();
    }

    @Test
    @DisplayName("Cancelling checks the rule first and is done as the owner, with no approver rights")
    void cancelAsOwner() throws IOException {
        String s = read("application/internal/HrSelfService.java");
        assertThat(s.contains("SelfServiceRules.cancelProblem(req.getEmployeeId().equals(emp.getId()), req.getStatus())")).isTrue();
        assertThat(s.contains("leaveService.cancel(tenantId, requestId, userId, reason, Set.of())")).isTrue();
        assertThat(s.contains("if (problem != null) throw new AccessDeniedException(problem);")).isTrue();
        assertThat(s.indexOf("if (problem != null)") < s.indexOf("leaveService.cancel(")).isTrue();
    }

    @Test
    @DisplayName("A payslip PDF is refused as not found unless it is own and issued")
    void pdfRefusal() throws IOException {
        String s = read("application/internal/HrSelfService.java");
        assertThat(s.contains("boolean own = slip.getEmployeeId().equals(emp.getId())")).isTrue();
        assertThat(s.contains("SelfServiceRules.mayReadOwnPayslip(own, PayRunWorkflowRules.isIssued(run.getStatus()))")).isTrue();
        String ref = s.substring(s.indexOf("mayReadOwnPayslip(own"));
        assertThat(ref.substring(0, ref.indexOf("return new PayslipPdfSource")).contains("ResourceNotFoundException")).isTrue();
    }

    @Test
    @DisplayName("A leaver is refused: the employee must pass the status rule")
    void leaverRefused() throws IOException {
        String s = read("application/internal/HrSelfService.java");
        assertThat(s.contains("!SelfServiceRules.mayUse(e.getStatus())")).isTrue();
        assertThat(s.contains("throw new AccessDeniedException(me.reason())")).isTrue();
    }
}
