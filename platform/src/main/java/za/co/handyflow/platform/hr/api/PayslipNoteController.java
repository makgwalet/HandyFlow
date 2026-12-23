package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.PayslipNoteService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** Notes from payroll staff to an employee about one payslip. The employee reads their own through "My pay". */
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "Payslip notes", description = "What payroll staff chose to tell an employee about their payslip")
public class PayslipNoteController {

    private final PayslipNoteService service;

    public record AddNote(UUID employeeId, String note) {}

    @GetMapping("/pay-runs/{id}/employee-notes")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)")
    @Operation(summary = "Every note payroll staff wrote to employees on this pay run, withdrawn ones included")
    public ResponseEntity<ApiResponse<List<PayslipNoteService.Note>>> list(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.forRun(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/pay-runs/{id}/employee-notes")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Write a note to one employee on this pay run. They see it on My pay once the run is issued. Nothing is copied from the internal points")
    public ResponseEntity<ApiResponse<PayslipNoteService.Note>> add(@PathVariable UUID id, @RequestBody AddNote body, Principal principal) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success("Note saved",
                service.add(TenantContext.getTenantIdAsObject(), id, body.employeeId(), body.note(), user(principal))));
    }

    @PostMapping("/pay-run-notes/{noteId}/withdraw")
    @PreAuthorize("T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)")
    @Operation(summary = "Withdraw a note so the employee no longer sees it. The words stay on record")
    public ResponseEntity<ApiResponse<String>> withdraw(@PathVariable UUID noteId, Principal principal) {
        service.withdraw(TenantContext.getTenantIdAsObject(), noteId, user(principal));
        return ResponseEntity.ok(ApiResponse.success("Note withdrawn", "WITHDRAWN"));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
