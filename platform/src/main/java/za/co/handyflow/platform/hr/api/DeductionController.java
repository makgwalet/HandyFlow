package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.hr.application.internal.DeductionService;
import za.co.handyflow.platform.hr.domain.model.DeductionRules;
import za.co.handyflow.platform.hr.dto.DeductionDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

/** Agreed deductions from net pay. Reading is for payroll reviewers; entering, pausing, cancelling and attaching consent is for payroll preparers. */
@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "Agreed deductions", description = "Loan repayments, union dues, attachment orders and staff purchases taken from net pay")
public class DeductionController {

    private static final String READ = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)";
    private static final String WRITE = "T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)";

    private final DeductionService service;

    @GetMapping("/deductions")
    @PreAuthorize(READ)
    @Operation(summary = "Agreed deductions, newest first. Filter by employee or by status ACTIVE, PAUSED or CANCELLED")
    public ResponseEntity<ApiResponse<List<DeductionDtos.View>>> list(@RequestParam(required = false) UUID employeeId, @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), employeeId, status)));
    }

    @GetMapping("/deductions/{id}")
    @PreAuthorize(READ)
    @Operation(summary = "One deduction with its history")
    public ResponseEntity<ApiResponse<DeductionDtos.Detail>> detail(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.detail(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/employees/{employeeId}/deductions")
    @PreAuthorize(WRITE)
    @Operation(summary = "Enter an agreed deduction. It must name the consent or order it rests on")
    public ResponseEntity<ApiResponse<DeductionDtos.View>> add(@PathVariable UUID employeeId, @RequestBody DeductionDtos.AddRequest req, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Deduction entered", service.add(TenantContext.getTenantIdAsObject(), employeeId, req, user(principal))));
    }

    @PostMapping("/deductions/{id}/pause")
    @PreAuthorize(WRITE)
    @Operation(summary = "Pause a deduction, with the reason")
    public ResponseEntity<ApiResponse<DeductionDtos.View>> pause(@PathVariable UUID id, @RequestBody DeductionDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Paused", service.setStatus(TenantContext.getTenantIdAsObject(), id, DeductionRules.PAUSED, req.reason(), user(principal))));
    }

    @PostMapping("/deductions/{id}/resume")
    @PreAuthorize(WRITE)
    @Operation(summary = "Resume a paused deduction, with the reason")
    public ResponseEntity<ApiResponse<DeductionDtos.View>> resume(@PathVariable UUID id, @RequestBody DeductionDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Resumed", service.setStatus(TenantContext.getTenantIdAsObject(), id, DeductionRules.ACTIVE, req.reason(), user(principal))));
    }

    @PostMapping("/deductions/{id}/cancel")
    @PreAuthorize(WRITE)
    @Operation(summary = "Cancel a deduction for good, with the reason. Past takes stay on the payslips")
    public ResponseEntity<ApiResponse<DeductionDtos.View>> cancel(@PathVariable UUID id, @RequestBody DeductionDtos.ChangeRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.setStatus(TenantContext.getTenantIdAsObject(), id, DeductionRules.CANCELLED, req.reason(), user(principal))));
    }

    @PostMapping("/deductions/{id}/instalment")
    @PreAuthorize(WRITE)
    @Operation(summary = "Change the amount taken each pay, with the reason")
    public ResponseEntity<ApiResponse<DeductionDtos.View>> instalment(@PathVariable UUID id, @RequestBody DeductionDtos.InstalmentRequest req, Principal principal) {
        return ResponseEntity.ok(ApiResponse.success("Changed", service.changeInstalment(TenantContext.getTenantIdAsObject(), id, req, user(principal))));
    }

    @GetMapping("/deductions/{id}/files")
    @PreAuthorize(READ)
    @Operation(summary = "The consent files attached to a deduction. Only these screens can open them")
    public ResponseEntity<ApiResponse<List<EvidenceResponse>>> files(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(service.files(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping(value = "/deductions/{id}/files", consumes = "multipart/form-data")
    @PreAuthorize(WRITE)
    @Operation(summary = "Attach the signed consent or the order")
    public ResponseEntity<ApiResponse<EvidenceResponse>> addFile(@PathVariable UUID id, @RequestParam("file") MultipartFile file, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("File attached",
                service.addFile(TenantContext.getTenantIdAsObject(), id, file, user(principal), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/deductions/{id}/files/{evidenceId}/download")
    @PreAuthorize(READ)
    @Operation(summary = "Download a consent file")
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID evidenceId) {
        EvidenceFacade.DownloadedEvidence f = service.download(TenantContext.getTenantIdAsObject(), id, evidenceId);
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + f.fileName().replace("\"", "") + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Cache-Control", "no-store")
                .contentType(org.springframework.http.MediaType.parseMediaType(f.contentType()))
                .body(f.content());
    }

    @PostMapping("/deductions/{id}/files/{evidenceId}/remove")
    @PreAuthorize(WRITE)
    @Operation(summary = "Take a file off a deduction, with the reason. The file is kept")
    public ResponseEntity<ApiResponse<Void>> removeFile(@PathVariable UUID id, @PathVariable UUID evidenceId, @RequestBody DeductionDtos.ChangeRequest req, Principal principal) {
        service.removeFile(TenantContext.getTenantIdAsObject(), id, evidenceId, req.reason(), user(principal));
        return ResponseEntity.ok(ApiResponse.success("File removed", null));
    }

    private static UUID user(Principal principal) {
        if (principal == null) return null;
        try { return UUID.fromString(principal.getName()); } catch (Exception e) { return null; }
    }
}
