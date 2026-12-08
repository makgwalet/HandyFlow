package za.co.handyflow.platform.internalaudit.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.internalaudit.application.internal.AuditRetentionService;
import za.co.handyflow.platform.internalaudit.application.internal.AuditRetentionService.Register;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/internal-audit/retention")
@RequiredArgsConstructor
@Tag(name = "Internal Audit - Retention and legal hold", description = "How long audit records are kept, and holding them for legal reasons")
public class AuditRetentionController {
    private final AuditRetentionService service;
    private final FeatureGuard featureGuard;

    public record YearsRequest(int years) {}
    public record HoldRequest(UUID engagementId, String reason) {}
    public record ReleaseRequest(String reason) {}

    private static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Johannesburg")); }
    private ResponseEntity<ApiResponse<Register>> ok(Register r) { featureGuard.requireModule("internal-audit"); return ResponseEntity.ok(ApiResponse.success(r)); }

    @GetMapping
    @PreAuthorize("hasAuthority('AUDIT_READ')")
    @Operation(summary = "Retention years, each engagement's retention state, and the legal holds. Nothing is deleted automatically.")
    public ResponseEntity<ApiResponse<Register>> register() { return ok(service.register(TenantContext.getTenantIdAsObject(), today())); }

    @PutMapping("/years")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_SETTINGS_MANAGE')")
    @Operation(summary = "How many years audit records are kept after an engagement ends (1 to 30)")
    public ResponseEntity<ApiResponse<Register>> setYears(@RequestBody YearsRequest req) {
        featureGuard.requireModule("internal-audit");
        service.setYears(TenantContext.getTenantIdAsObject(), req.years(), TenantContext.getCurrentUserId());
        return ok(service.register(TenantContext.getTenantIdAsObject(), today()));
    }

    @PostMapping("/holds")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Place a legal hold on one engagement, or on all engagements when no engagement is given. Needs a reason.")
    public ResponseEntity<ApiResponse<Register>> place(@RequestBody HoldRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.place(TenantContext.getTenantIdAsObject(), req.engagementId(), req.reason(), TenantContext.getCurrentUserId(), today()));
    }

    @PostMapping("/holds/{id}/release")
    @PreAuthorize("hasAnyAuthority('AUDIT_ADMIN', 'AUDIT_HEAD_APPROVE')")
    @Operation(summary = "Release a legal hold, with a reason. The hold stays on record.")
    public ResponseEntity<ApiResponse<Register>> release(@PathVariable UUID id, @RequestBody ReleaseRequest req) {
        featureGuard.requireModule("internal-audit");
        return ok(service.release(TenantContext.getTenantIdAsObject(), id, req.reason(), TenantContext.getCurrentUserId(), today()));
    }
}
