package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.MethodologyService;
import za.co.handyflow.platform.auditpractice.application.internal.MethodologyService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The firm's methodology library: audit programmes and workpaper templates. */
@RestController
@RequestMapping("/api/v1/audit-practice/methodology")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Methodology")
public class MethodologyController {

    public record CreateBody(String kind, String name, String description) {}
    public record BodyBody(String body) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final MethodologyService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Row>>> list() { return ok(service.list(tenant())); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> create(@RequestBody CreateBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Template added", service.create(tenant(), b.kind(), b.name(), b.description(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/starters") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<MethodologyService.Imported>> starters() {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Starter drafts added", service.importStarters(tenant(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{id}") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Detail>> detail(@PathVariable UUID id) { return ok(service.detail(tenant(), id)); }

    @PostMapping("/{id}/versions") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> newVersion(@PathVariable UUID id) { return ok(service.newVersion(tenant(), id, TenantContext.getCurrentUserId())); }

    @PutMapping("/{id}/versions/{versionId}/body") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> body(@PathVariable UUID id, @PathVariable UUID versionId, @RequestBody BodyBody b) { return ok(service.setBody(tenant(), id, versionId, b.body())); }

    @PostMapping("/{id}/versions/{versionId}/procedures") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> addProcedure(@PathVariable UUID id, @PathVariable UUID versionId, @RequestBody NewProcedure p) { return ok(service.addProcedure(tenant(), id, versionId, p)); }

    @DeleteMapping("/{id}/versions/{versionId}/procedures/{procedureId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> removeProcedure(@PathVariable UUID id, @PathVariable UUID versionId, @PathVariable UUID procedureId) { return ok(service.removeProcedure(tenant(), id, versionId, procedureId)); }

    @PostMapping("/{id}/versions/{versionId}/publish") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> publish(@PathVariable UUID id, @PathVariable UUID versionId) { return ok(service.publish(tenant(), id, versionId, TenantContext.getCurrentUserId())); }

    @DeleteMapping("/{id}/versions/{versionId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Detail>> removeDraft(@PathVariable UUID id, @PathVariable UUID versionId) { return ok(service.removeDraft(tenant(), id, versionId)); }
}
