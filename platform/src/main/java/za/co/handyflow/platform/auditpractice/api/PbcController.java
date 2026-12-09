package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.PbcService;
import za.co.handyflow.platform.auditpractice.application.internal.PbcService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The firm's request list (PBC) and evidence index for an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/pbc")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Requests and evidence")
public class PbcController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final PbcService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("externalaudit");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Overview>> overview(@PathVariable UUID id) { return ok(service.overview(tenant(), id)); }

    @PostMapping("/items") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> add(@PathVariable UUID id, @RequestBody ItemBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Request added", service.addItem(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/items/{itemId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> edit(@PathVariable UUID id, @PathVariable UUID itemId, @RequestBody ItemBody b) { return ok(service.editItem(tenant(), id, itemId, b)); }

    @PostMapping("/items/{itemId}/status") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> move(@PathVariable UUID id, @PathVariable UUID itemId, @RequestBody MoveBody b) { return ok(service.move(tenant(), id, itemId, b, TenantContext.getCurrentUserId())); }

    @GetMapping("/items/{itemId}/history") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Event>>> history(@PathVariable UUID id, @PathVariable UUID itemId) { return ok(service.history(tenant(), id, itemId)); }

    @PostMapping("/evidence") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> addEvidence(@PathVariable UUID id, @RequestBody EvidenceBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Evidence recorded", service.addEvidence(tenant(), id, b, TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/evidence/{evidenceId}") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Overview>> removeEvidence(@PathVariable UUID id, @PathVariable UUID evidenceId) { return ok(service.removeEvidence(tenant(), id, evidenceId)); }
}
