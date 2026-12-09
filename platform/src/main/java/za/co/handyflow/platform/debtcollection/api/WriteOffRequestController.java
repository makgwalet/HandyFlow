package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.WriteOffApprovalService;
import za.co.handyflow.platform.debtcollection.application.internal.WriteOffApprovalService.Request;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Two-person write-off. Asking, deciding and cancelling are supervisor actions, as the direct write-off is. */
@RestController
@RequestMapping("/api/v1/debtcollection")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Write-off approval")
public class WriteOffRequestController {

    public record CreateBody(BigDecimal amount, String reason) {}
    public record NoteBody(String note) {}

    private final WriteOffApprovalService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/cases/{caseId}/write-off-requests")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Ask for a write-off. A different supervisor decides it")
    public ResponseEntity<ApiResponse<Request>> request(@PathVariable UUID caseId, @RequestBody CreateBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Requested",
                service.request(TenantContext.getTenantIdAsObject(), caseId, b.amount(), b.reason(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/cases/{caseId}/write-off-requests")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<List<Request>>> forCase(@PathVariable UUID caseId) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.forCase(TenantContext.getTenantIdAsObject(), caseId)));
    }

    @GetMapping("/write-off-requests/pending")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<List<Request>>> pending() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.pending(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/write-off-requests/pending-with-case")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Waiting write-off requests with case number, debtor and amount outstanding, oldest first")
    public ResponseEntity<ApiResponse<List<WriteOffApprovalService.PendingRow>>> pendingWithCase() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.pendingWithCase(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/write-off-requests/{id}/approve")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Approve and carry out the write-off. The person who asked cannot approve unless nobody else could")
    public ResponseEntity<ApiResponse<Request>> approve(@PathVariable UUID id, @RequestBody(required = false) NoteBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Approved",
                service.approve(TenantContext.getTenantIdAsObject(), id, b == null ? null : b.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/write-off-requests/{id}/reject")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Request>> reject(@PathVariable UUID id, @RequestBody NoteBody b) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Declined",
                service.reject(TenantContext.getTenantIdAsObject(), id, b.note(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/write-off-requests/{id}/cancel")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Request>> cancel(@PathVariable UUID id) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Cancelled",
                service.cancel(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
