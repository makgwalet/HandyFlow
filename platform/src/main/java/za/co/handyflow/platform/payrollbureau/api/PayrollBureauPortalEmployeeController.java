package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.payrollbureau.application.internal.PayEmployeeAccessService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayEmployeeSelfService;
import za.co.handyflow.platform.payrollbureau.dto.PayEmployeeAccessDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.ClientLeave;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.LeaveRequest;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/** An employee's own self-service. Every path starts from the employee's access id, which must belong to the signed-in person. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/portal/me")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Payroll Bureau Employee Self-Service", description = "An employee's own payslips, leave, certificates and bank details")
public class PayrollBureauPortalEmployeeController {

    private final PayEmployeeSelfService service;
    private final PayEmployeeAccessService accessService;

    @GetMapping
    @Operation(summary = "The employers this person has employee access to")
    public ResponseEntity<ApiResponse<List<MyAccess>>> mine() {
        return ResponseEntity.ok(ApiResponse.success(service.mine(user())));
    }

    @PostMapping("/link")
    @Operation(summary = "Add an employer's invite to an existing sign-in")
    public ResponseEntity<ApiResponse<MyAccess>> link(@Valid @RequestBody LinkRequest req) {
        return ResponseEntity.ok(ApiResponse.success(accessService.link(user(), req.inviteToken(), req.idLast4())));
    }

    @GetMapping("/{accessId}/payslips")
    @Operation(summary = "My payslips from finalised pay runs")
    public ResponseEntity<ApiResponse<List<MyPayslip>>> payslips(@PathVariable UUID accessId) {
        return ResponseEntity.ok(ApiResponse.success(service.payslips(user(), accessId)));
    }

    @GetMapping("/{accessId}/payslips/{payslipId}/pdf")
    @Operation(summary = "Download one of my payslips")
    public ResponseEntity<byte[]> payslipPdf(@PathVariable UUID accessId, @PathVariable UUID payslipId) {
        return pdf(service.payslipPdf(user(), accessId, payslipId), "payslip.pdf");
    }

    @GetMapping("/{accessId}/certificates")
    @Operation(summary = "My tax certificate copies that my employer has made available")
    public ResponseEntity<ApiResponse<List<MyCertificate>>> certificates(@PathVariable UUID accessId) {
        return ResponseEntity.ok(ApiResponse.success(service.certificates(user(), accessId)));
    }

    @GetMapping("/{accessId}/certificates/pdf")
    @Operation(summary = "Download my tax certificate copy for a period")
    public ResponseEntity<byte[]> certificatePdf(@PathVariable UUID accessId, @RequestParam String period, @RequestParam int taxYear) {
        return pdf(service.certificatePdf(user(), accessId, period, taxYear), "tax-certificate-copy.pdf");
    }

    @GetMapping("/{accessId}/leave")
    @Operation(summary = "My leave balances and requests")
    public ResponseEntity<ApiResponse<ClientLeave>> leave(@PathVariable UUID accessId) {
        return ResponseEntity.ok(ApiResponse.success(service.leave(user(), accessId)));
    }

    @PostMapping("/{accessId}/leave/requests")
    @Operation(summary = "Ask for leave")
    public ResponseEntity<ApiResponse<LeaveRequest>> askLeave(@PathVariable UUID accessId, @Valid @RequestBody LeaveAsk req) {
        return ResponseEntity.ok(ApiResponse.success(service.askLeave(user(), accessId, req)));
    }

    @PostMapping("/{accessId}/leave/requests/{id}/withdraw")
    @Operation(summary = "Withdraw a leave request that has not been decided")
    public ResponseEntity<ApiResponse<LeaveRequest>> withdraw(@PathVariable UUID accessId, @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.withdrawLeave(user(), accessId, id)));
    }

    @GetMapping("/{accessId}/bank")
    @Operation(summary = "My bank details (account number hidden) and whether a change is waiting")
    public ResponseEntity<ApiResponse<MyBank>> bank(@PathVariable UUID accessId) {
        return ResponseEntity.ok(ApiResponse.success(service.bank(user(), accessId)));
    }

    @PostMapping("/{accessId}/bank")
    @Operation(summary = "Ask for new bank details; bureau staff check it before it takes effect")
    public ResponseEntity<ApiResponse<MyBank>> askBank(@PathVariable UUID accessId, @Valid @RequestBody BankChangeRequest req) {
        return ResponseEntity.ok(ApiResponse.success(service.askBankChange(user(), accessId, req)));
    }

    private ResponseEntity<byte[]> pdf(byte[] body, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "no-store")
                .contentType(MediaType.APPLICATION_PDF)
                .body(body);
    }

    private UUID user() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }
}
