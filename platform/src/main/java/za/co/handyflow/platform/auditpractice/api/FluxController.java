package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.FluxService;
import za.co.handyflow.platform.auditpractice.application.internal.FluxService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Flux review of an engagement. */
@RestController
@RequestMapping("/api/v1/audit-practice/engagements/{id}/flux")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Flux")
public class FluxController {

    private static final String READ = "hasAnyAuthority('AUDITPRACTICE_READ','AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final FluxService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<Flux>> flux(@PathVariable UUID id) { return ok(service.flux(tenant(), id)); }

    @GetMapping("/history") @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<Version>>> history(@PathVariable UUID id, @RequestParam String caption) { return ok(service.history(tenant(), id, caption)); }

    @PutMapping("/settings") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Flux>> settings(@PathVariable UUID id, @RequestBody Settings b) { return ok(service.setSettings(tenant(), id, b, TenantContext.getCurrentUserId())); }

    @PostMapping("/explanations") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Flux>> explain(@PathVariable UUID id, @RequestBody ExplainBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Explanation recorded", service.explain(tenant(), id, b, TenantContext.getCurrentUserId())));
    }
}
