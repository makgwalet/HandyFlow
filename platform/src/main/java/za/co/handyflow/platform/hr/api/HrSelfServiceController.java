package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.HrSelfService;
import za.co.handyflow.platform.hr.application.internal.PayslipNoteService;
import za.co.handyflow.platform.hr.application.internal.PayslipPdfGenerator;
import za.co.handyflow.platform.hr.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/**
 * "My pay" and "My leave" for anyone with a login that is linked to an employee record. No employee id is taken from the address: the person
 * is found from the login, so these calls can only ever show or change the signed-in person's own record.
 */
@RestController
@RequestMapping("/api/v1/hr/me")
@RequiredArgsConstructor
@Tag(name = "Employee self-service", description = "My pay and my leave")
public class HrSelfServiceController {

    private final HrSelfService self;
    private final PayslipPdfGenerator payslipPdfGenerator;
    private final PayslipNoteService payslipNotes;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Whether the signed-in person has a linked employee record, and who it is")
    public ResponseEntity<ApiResponse<SelfServiceDtos.Me>> me(Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(self.me(TenantContext.getTenantIdAsObject(), user(principal))));
    }

    @GetMapping("/payslips")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My payslips. Only those of runs that have been issued")
    public ResponseEntity<ApiResponse<List<PayslipResponse>>> payslips(Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(self.payslips(TenantContext.getTenantIdAsObject(), user(principal))));
    }

    @GetMapping("/payslips/{id}/notes")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "What payroll staff wrote to me about one of my payslips. Only my own, only once its run is issued, and never the internal pay run points")
    public ResponseEntity<ApiResponse<List<PayslipNoteService.OwnNote>>> payslipNotes(@PathVariable UUID id, Principal principal) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var src = self.payslipForPdf(tenantId, user(principal), id);
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(ApiResponse.success(payslipNotes.ownNotes(tenantId, src.run().getId(), src.employee().getId())));
    }

    @GetMapping("/payslips/{id}/pdf")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Download one of my payslips as a PDF")
    public ResponseEntity<byte[]> payslipPdf(@PathVariable UUID id, Principal principal) {
        var tenantId = TenantContext.getTenantIdAsObject();
        var src = self.payslipForPdf(tenantId, user(principal), id);
        // Leave balances as they stand today. A payslip is never refused because leave could not be read.
        var today = za.co.handyflow.platform.shared.BusinessTime.sastToday();
        List<LeaveBalanceResponse> leave;
        try {
            leave = self.balances(tenantId, user(principal), today.getYear());
        } catch (RuntimeException e) {
            leave = List.of();
        }
        byte[] pdf = payslipPdfGenerator.generate(tenantId, src.slip(), src.employee(), src.run(), leave, today);
        return ResponseEntity.ok()
                .header("Content-Type", "application/pdf")
                .header("Cache-Control", "no-store")
                .header("Content-Disposition", "attachment; filename=\"Payslip " + src.employee().getEmployeeNumber() + " " + src.run().getPayRunNumber() + ".pdf\"")
                .body(pdf);
    }

    @GetMapping("/leave-balances")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My leave balances for a year (this year when none is given)")
    public ResponseEntity<ApiResponse<List<LeaveBalanceResponse>>> balances(@RequestParam(defaultValue = "0") int year, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(self.balances(TenantContext.getTenantIdAsObject(), user(principal), year)));
    }

    @GetMapping("/leave-requests")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "My leave requests")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponse>>> requests(@RequestParam(required = false) String status,
                                                                          @PageableDefault(size = 100) Pageable pageable, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success(self.requests(TenantContext.getTenantIdAsObject(), user(principal), status, pageable)));
    }

    @PostMapping("/leave-requests")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Ask for leave for myself")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> submit(@RequestBody SelfServiceDtos.LeaveRequestBody body, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Leave request submitted",
                self.submit(TenantContext.getTenantIdAsObject(), user(principal), body)));
    }

    @PostMapping("/leave-requests/{id}/cancel")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Cancel my own leave request while it is still waiting for approval")
    public ResponseEntity<ApiResponse<LeaveRequestResponse>> cancel(@PathVariable UUID id,
                                                                    @RequestBody(required = false) SelfServiceDtos.CancelBody body, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Leave request cancelled",
                self.cancel(TenantContext.getTenantIdAsObject(), user(principal), id, body == null ? null : body.reason())));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); }
        catch (Exception e) { return null; }
    }
}
