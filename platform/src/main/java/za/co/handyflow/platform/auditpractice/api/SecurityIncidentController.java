package za.co.handyflow.platform.auditpractice.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.auditpractice.application.internal.SecurityIncidentService;
import za.co.handyflow.platform.auditpractice.application.internal.SecurityIncidentService.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** The firm's security incident register. Incidents are sensitive, so reading and writing both need the manage permission. */
@RestController("auditPracticeSecurityIncidentController")
@RequestMapping("/api/v1/audit-practice/security-incidents")
@RequiredArgsConstructor
@Tag(name = "Audit Practice - Security incidents")
public class SecurityIncidentController {

    private static final String MANAGE = "hasAnyAuthority('AUDITPRACTICE_MANAGE','AUDITPRACTICE_ADMIN')";

    private final SecurityIncidentService service;
    private final FeatureGuard featureGuard;

    private TenantId tenant() {
        featureGuard.requireModule("auditpractice");
        return TenantContext.getTenantIdAsObject();
    }

    @GetMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<List<Incident>>> list() { return ResponseEntity.ok(ApiResponse.success(service.list(tenant()))); }

    @PostMapping @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Incident>> create(@RequestBody CreateBody b) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Incident recorded", service.create(tenant(), b, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/assess") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Incident>> assess(@PathVariable UUID id, @RequestBody AssessBody b) { return ResponseEntity.ok(ApiResponse.success(service.assess(tenant(), id, b, TenantContext.getCurrentUserId()))); }

    @PostMapping("/{id}/notified") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Incident>> notified(@PathVariable UUID id, @RequestBody NotifyBody b) { return ResponseEntity.ok(ApiResponse.success(service.notified(tenant(), id, b, TenantContext.getCurrentUserId()))); }

    @PostMapping("/{id}/status") @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Incident>> move(@PathVariable UUID id, @RequestBody MoveBody b) { return ResponseEntity.ok(ApiResponse.success(service.move(tenant(), id, b, TenantContext.getCurrentUserId()))); }
}
