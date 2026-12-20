package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyMaintenanceJobService;
import za.co.handyflow.platform.property.application.internal.PropertyMaintenanceJobService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Contractors, quotes, approvals, completion and recharge for maintenance requests (PR-25). Job routes sit under the request id so the property scope check applies. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property maintenance jobs")
public class PropertyMaintenanceJobController {

    private final PropertyMaintenanceJobService service;
    private final FeatureGuard featureGuard;

    public record AppointRequest(UUID contractorId, String note) {}
    public record RechargeRequest(String to) {}
    public record ActiveRequest(boolean active) {}
    public record LimitRequest(java.math.BigDecimal limit) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }
    private static boolean approver() {
        var a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(x -> x.equals("PROPERTY_APPROVE") || x.equals("PROPERTY_ADMIN"));
    }
    private static za.co.handyflow.platform.shared.TenantId t() { return TenantContext.getTenantIdAsObject(); }

    @GetMapping("/contractors")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Contractor>>> contractors(@RequestParam(defaultValue = "true") boolean activeOnly) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.contractors(t(), activeOnly)));
    }

    @PostMapping("/contractors")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Contractor>> addContractor(@RequestBody ContractorRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Added", service.addContractor(t(), req)));
    }

    @PutMapping("/contractors/{id}/active")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> active(@PathVariable UUID id, @RequestBody ActiveRequest req) {
        featureGuard.requireModule("property");
        service.setActive(t(), id, req.active());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/owners/{ownerId}/spend-limit")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<LimitRequest>> getLimit(@PathVariable UUID ownerId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(new LimitRequest(service.getOwnerLimit(t(), ownerId))));
    }

    @PutMapping("/owners/{ownerId}/spend-limit")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> limit(@PathVariable UUID ownerId, @RequestBody LimitRequest req) {
        featureGuard.requireModule("property");
        service.setOwnerLimit(t(), ownerId, req.limit());
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/maintenance/{requestId}/jobs")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Job>>> jobs(@PathVariable UUID requestId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.jobs(t(), requestId)));
    }

    @PostMapping("/maintenance/{requestId}/jobs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> appoint(@PathVariable UUID requestId, @RequestBody AppointRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Contractor added", service.appoint(t(), requestId, req.contractorId(), req.note(), user())));
    }

    @PostMapping("/maintenance/{requestId}/jobs/{jobId}/quote")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> quote(@PathVariable UUID requestId, @PathVariable UUID jobId, @RequestBody QuoteRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Quote saved", service.quote(t(), requestId, jobId, req)));
    }

    @PostMapping("/maintenance/{requestId}/jobs/{jobId}/approve")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> approve(@PathVariable UUID requestId, @PathVariable UUID jobId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Approved", service.approve(t(), requestId, jobId, approver(), user())));
    }

    @PostMapping("/maintenance/{requestId}/jobs/{jobId}/cancel")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> cancel(@PathVariable UUID requestId, @PathVariable UUID jobId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Cancelled", service.cancel(t(), requestId, jobId)));
    }

    @PostMapping("/maintenance/{requestId}/jobs/{jobId}/complete")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> complete(@PathVariable UUID requestId, @PathVariable UUID jobId, @RequestBody CompleteRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Job completed", service.complete(t(), requestId, jobId, req, approver(), user())));
    }

    @PostMapping("/maintenance/{requestId}/jobs/{jobId}/recharge")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Job>>> recharge(@PathVariable UUID requestId, @PathVariable UUID jobId, @RequestBody RechargeRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Recharged", service.recharge(t(), requestId, jobId, req.to(), user())));
    }
}
