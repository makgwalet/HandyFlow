package za.co.handyflow.platform.hr.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.hr.application.internal.TaxYearAdminService;
import za.co.handyflow.platform.hr.dto.TaxYearApprovalRequest;
import za.co.handyflow.platform.hr.dto.TaxYearDetailResponse;
import za.co.handyflow.platform.hr.dto.TaxYearDraftRequest;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/** Platform administrators enter a tax year and a second administrator approves it. Payroll never uses a draft. */
@RestController
@RequestMapping("/api/v1/admin/hr/tax-years")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('ADMIN_STATUTORY_MANAGE')")
@Tag(name = "Admin HR tax years", description = "Enter and approve the statutory figures of a tax year")
public class TaxYearAdminController {

    private final TaxYearAdminService service;

    @GetMapping
    @PreAuthorize("hasAuthority('ADMIN_CATALOGUE_READ')")
    @Operation(summary = "Every tax year with its figures, state and any problems")
    public ResponseEntity<ApiResponse<List<TaxYearDetailResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(service.list()));
    }

    @PutMapping
    @Operation(summary = "Save a tax year as a draft (replaces an earlier draft of the same year). Not used by payroll until approved")
    public ResponseEntity<ApiResponse<TaxYearDetailResponse>> saveDraft(@RequestBody TaxYearDraftRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Draft saved", service.saveDraft(req, adminId(auth))));
    }

    @PostMapping("/{taxYear}/approve")
    @Operation(summary = "Approve a draft. Must be a different administrator from the one who entered it")
    public ResponseEntity<ApiResponse<TaxYearDetailResponse>> approve(@PathVariable int taxYear, @RequestBody TaxYearApprovalRequest req, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Tax year approved", service.approve(taxYear, adminId(auth), req == null ? null : req.note())));
    }

    @DeleteMapping("/{taxYear}")
    @Operation(summary = "Throw away a draft")
    public ResponseEntity<ApiResponse<Void>> discard(@PathVariable int taxYear) {
        service.discard(taxYear);
        return ResponseEntity.ok(ApiResponse.success("Draft discarded", null));
    }

    private static UUID adminId(Authentication auth) {
        try { return UUID.fromString(String.valueOf(auth.getPrincipal())); }
        catch (Exception e) { return null; }
    }
}
