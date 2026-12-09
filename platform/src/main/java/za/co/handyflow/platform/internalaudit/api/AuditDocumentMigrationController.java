package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentMigrationService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentMigrationService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/document-migration")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Document migration", description = "Moving workpaper file bytes into the Documents service. Discovery and mapping only so far: nothing is copied.")
public class AuditDocumentMigrationController {
    private final AuditDocumentMigrationService service;
    private final za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentBackfillService backfill;
    private final za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentCutoverService cutover;
    private final FeatureGuard featureGuard;

    public record DiscoverBody(Integer limit) {}
    public record ReasonBody(String reason) {}
    public record CutoverBody(Integer limit, UUID engagementId) {}
    public record RollbackBody(UUID engagementId) {}

    private static <T> ResponseEntity<ApiResponse<T>> ok(T t) { return ResponseEntity.ok(ApiResponse.success(t)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Where the move stands: files by status, percent done, and the files that need attention")
    public ResponseEntity<ApiResponse<Overview>> overview() { featureGuard.requireModule("internal-audit"); return ok(service.overview(TenantContext.getTenantIdAsObject())); }

    @PostMapping("/discover")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Record the next batch of stored file versions (up to 500) and where each starts. Repeatable; copies nothing and changes no stored file.")
    public ResponseEntity<ApiResponse<DiscoveryResult>> discover(@RequestBody(required = false) DiscoverBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(service.discover(TenantContext.getTenantIdAsObject(), b == null || b.limit() == null ? 200 : b.limit(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/items/{id}/exclude")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Leave a file out of the move, with a reason. The stored file is untouched.")
    public ResponseEntity<ApiResponse<Void>> exclude(@PathVariable UUID id, @RequestBody ReasonBody b) {
        featureGuard.requireModule("internal-audit");
        service.exclude(TenantContext.getTenantIdAsObject(), id, b.reason(), TenantContext.getCurrentUserId());
        return ok(null);
    }

    @PostMapping("/items/{id}/include")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Put a file that was left out back into the move")
    public ResponseEntity<ApiResponse<Void>> include(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        service.include(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ok(null);
    }

    @PostMapping("/copy")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Copy the next batch (up to 100) of pending file versions into the Documents service, in version order. Source files are only read. Nothing reads from Documents yet.")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentBackfillService.BatchResult>> copy(@RequestBody(required = false) DiscoverBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(backfill.copyBatch(TenantContext.getTenantIdAsObject(), b == null || b.limit() == null ? 25 : b.limit(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/verify")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Read the next batch (up to 100) of copied files back from the Documents service and compare checksum, size and type with the source")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentBackfillService.VerifyResult>> verify(@RequestBody(required = false) DiscoverBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(backfill.verifyBatch(TenantContext.getTenantIdAsObject(), b == null || b.limit() == null ? 25 : b.limit(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/items/{id}/retry")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Try a failed or held file again. A file that failed its check is checked again, not copied again.")
    public ResponseEntity<ApiResponse<Void>> retry(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        backfill.retry(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ok(null);
    }

    @PostMapping("/recover")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Put back files stuck in copying for more than fifteen minutes")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> recover() {
        featureGuard.requireModule("internal-audit");
        return ok(Map.of("putBack", backfill.recover(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/cutover")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Serve the next batch (up to 100) of verified files from the Documents service. Each is read back once more first. Pass an engagement to pilot on one. The database copy is left untouched.")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.internalaudit.application.internal.AuditDocumentCutoverService.CutoverResult>> cutover(@RequestBody(required = false) CutoverBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(cutover.cutover(TenantContext.getTenantIdAsObject(), b == null ? null : b.engagementId(), b == null || b.limit() == null ? 25 : b.limit(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/rollback")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Serve every cut-over file (or one engagement's) from the database again. Takes effect at once; the copies stay in Documents.")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> rollback(@RequestBody(required = false) RollbackBody b) {
        featureGuard.requireModule("internal-audit");
        return ok(Map.of("rolledBack", cutover.rollback(TenantContext.getTenantIdAsObject(), b == null ? null : b.engagementId(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/items/{id}/rollback")
    @PreAuthorize("hasAuthority('AUDIT_DOCUMENT_MIGRATE')")
    @Operation(summary = "Serve one cut-over file from the database again")
    public ResponseEntity<ApiResponse<Void>> rollbackItem(@PathVariable UUID id) {
        featureGuard.requireModule("internal-audit");
        cutover.rollbackItem(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ok(null);
    }
}
