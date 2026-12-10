package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.BusinessReleaseService;
import za.co.handyflow.platform.auditpractice.application.internal.ReleaseService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

@RestController("auditPracticeReleaseController")
@RequestMapping("/api/v1/audit-practice")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Release to client", description = "A firm sends issued documents to a linked client; the client reads them")
public class ReleaseController {

    public record LinkAllowBody(boolean allowed) {}

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String BUSINESS = "hasAuthority('EXTERNAL_AUDIT_INVITE')";

    private final ReleaseService firm;
    private final BusinessReleaseService business;
    private final FeatureGuard featureGuard;

    private TenantId firmTenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    // ---- the firm's side ----

    @GetMapping("/engagements/{id}/releases") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<ReleaseService.Overview>> overview(@PathVariable UUID id) { return ok(firm.overview(firmTenant(), id)); }

    @PostMapping("/engagements/{id}/releases") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ReleaseService.Overview>> release(@PathVariable UUID id, @RequestBody ReleaseService.ReleaseBody b) {
        return ok(firm.release(firmTenant(), id, b, TenantContext.getCurrentUserId()));
    }

    // ---- the business's side ----

    @GetMapping("/business/firm-releases") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessReleaseService.Item>>> mine() { return ok(business.list(TenantContext.getTenantIdAsObject())); }

    @GetMapping("/business/firm-releases/{rid}") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<BusinessReleaseService.Document>> read(@PathVariable UUID rid) { return ok(business.read(TenantContext.getTenantIdAsObject(), rid)); }

    @PostMapping("/business/firm-releases/{rid}/acknowledge") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<List<BusinessReleaseService.Item>>> acknowledge(@PathVariable UUID rid, @RequestBody BusinessReleaseService.AckBody b) {
        return ok(business.acknowledge(TenantContext.getTenantIdAsObject(), rid, b == null ? null : b.note(), TenantContext.getCurrentUserId()));
    }

    @PostMapping("/business/firm-links/{lid}/requests") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<Void>> allowRequests(@PathVariable UUID lid, @RequestBody LinkAllowBody b) {
        business.allowRequests(TenantContext.getTenantIdAsObject(), lid, b.allowed());
        return ok(null);
    }

    @PostMapping("/business/firm-links/{lid}/releases") @PreAuthorize(BUSINESS)
    public ResponseEntity<ApiResponse<Void>> allow(@PathVariable UUID lid, @RequestBody LinkAllowBody b) {
        business.allow(TenantContext.getTenantIdAsObject(), lid, b.allowed());
        return ok(null);
    }
}
