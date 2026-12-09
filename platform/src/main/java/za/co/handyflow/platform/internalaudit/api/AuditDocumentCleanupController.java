package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentCleanupService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentCleanupService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/document-migration")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Document cleanup", description = "Releasing the old database copy of workpaper files once they are in the Documents service. Only when every condition is met.")
public class AuditDocumentCleanupController {
    private final AuditDocumentCleanupService service;
    private final FeatureGuard featureGuard;

    public record SampleBody(Integer sample) {}
    public record ConfirmBody(String gate, String note) {}
    public record ReleaseBody(Integer limit) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(T t) { return ResponseEntity.ok(ApiResponse.success(t)); }

    @GetMapping("/cleanup")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_CLEANUP')")
    @Operation(summary = "Whether the old database copies may be released, what is blocking it, and how many files are eligible")
    public ResponseEntity<ApiResponse<Readiness>> readiness() {
        featureGuard.requireModule("internal-audit");
        return ok(service.readiness(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/cleanup/retrieval-test")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_CLEANUP')")
    @Operation(summary = "Read a random sample (default 25, up to 50) of cut-over files straight from Documents and compare with the source checksums. A pass records the retrieval confirmation.")
    public ResponseEntity<ApiResponse<TestResult>> retrievalTest(@RequestBody(required = false) SampleBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.retrievalTest(TenantContext.getTenantIdAsObject(), b == null || b.sample() == null ? 25 : b.sample(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/cleanup/confirm")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_CLEANUP')")
    @Operation(summary = "Record that backups were verified (BACKUPS_VERIFIED) or give the owner approval (OWNER_APPROVAL). A note is required. Counts for 14 days.")
    public ResponseEntity<ApiResponse<Void>> confirm(@RequestBody ConfirmBody b) {
        featureGuard.requireModule("internal-audit");
        service.confirm(TenantContext.getTenantIdAsObject(), b.gate(), b.note(), TenantContext.getCurrentUserId());
        return ok(null);
    }

    @PostMapping("/cleanup/release")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_CLEANUP')")
    @Operation(summary = "Blank the database copy of the next batch (default 25, up to 100) of files that have been cut over for the whole rollback period. Refused unless every condition is met; the approver cannot also release.")
    public ResponseEntity<ApiResponse<ReleaseResult>> release(@RequestBody(required = false) ReleaseBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.release(TenantContext.getTenantIdAsObject(), b == null || b.limit() == null ? 25 : b.limit(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/items/{id}/restore")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_CLEANUP')")
    @Operation(summary = "Put a released file's bytes back into the database from Documents (checked against the source checksum)")
    public ResponseEntity<ApiResponse<Void>> restore(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        service.restore(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ok(null);
    }
}
