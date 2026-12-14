package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.projects.application.internal.ProjectSubcontractRetentionService;
import za.co.handyflow.platform.projects.application.internal.ProjectSubcontractService;
import za.co.handyflow.platform.projects.dto.SubcontractRetentionDtos;
import za.co.handyflow.platform.projects.dto.SubcontractDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Subcontract packages and orders. The path contains "subcontracts", a cost segment, so the access interceptor already limits it to
 * project roles with cost visibility; every method also asks for PM_COST_READ. Awarding (issuing) and cancelling need PM_APPROVE.
 */
@Validated
@RestController
@RequestMapping("/api/v1/projects/{projectId}/subcontracts")
@RequiredArgsConstructor
@Tag(name = "Subcontracts", description = "Packages and subcontract orders")
public class ProjectSubcontractController {

    private static final String READ    = "hasAuthority('PM_READ') and hasAuthority('PM_COST_READ')";
    private static final String WRITE   = "hasAuthority('PM_WRITE') and hasAuthority('PM_COST_READ')";
    private static final String APPROVE = "hasAuthority('PM_APPROVE') and hasAuthority('PM_COST_READ')";

    private final ProjectSubcontractService service;
    private final ProjectSubcontractRetentionService retention;

    @GetMapping("/packages")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<PackageResponse>>> packages(@PathVariable UUID projectId) {
        return ok(service.packages(tenant(), projectId));
    }

    @PostMapping("/packages")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<PackageResponse>> createPackage(@PathVariable UUID projectId, @Valid @RequestBody PackageRequest req) {
        return ok(service.createPackage(tenant(), projectId, req));
    }

    @PutMapping("/packages/{packageId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<PackageResponse>> updatePackage(@PathVariable UUID projectId, @PathVariable UUID packageId,
                                                                      @Valid @RequestBody PackageRequest req) {
        return ok(service.updatePackage(tenant(), projectId, packageId, req));
    }

    @PostMapping("/packages/{packageId}/close")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<PackageResponse>> closePackage(@PathVariable UUID projectId, @PathVariable UUID packageId) {
        return ok(service.closePackage(tenant(), projectId, packageId));
    }

    @GetMapping("/suppliers")
    @PreAuthorize(READ)
    @Operation(summary = "Active suppliers to choose a subcontractor from")
    public ResponseEntity<ApiResponse<List<SupplierView>>> suppliers(@PathVariable UUID projectId, @RequestParam(required = false) String q) {
        return ok(service.suppliers(tenant(), projectId, q));
    }

    @GetMapping("/orders")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<OrderResponse>>> orders(@PathVariable UUID projectId) {
        return ok(service.orders(tenant(), projectId));
    }

    @GetMapping("/orders/{orderId}")
    @PreAuthorize(READ)
    @Operation(summary = "An order with its lines and the supplier's compliance as it is now")
    public ResponseEntity<ApiResponse<OrderDetail>> detail(@PathVariable UUID projectId, @PathVariable UUID orderId) {
        return ok(service.detail(tenant(), projectId, orderId));
    }

    @PostMapping("/orders")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<OrderDetail>> create(@PathVariable UUID projectId, @Valid @RequestBody OrderRequest req) {
        return ok(service.create(tenant(), projectId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PutMapping("/orders/{orderId}")
    @PreAuthorize(WRITE)
    public ResponseEntity<ApiResponse<OrderDetail>> update(@PathVariable UUID projectId, @PathVariable UUID orderId, @Valid @RequestBody OrderRequest req) {
        return ok(service.update(tenant(), projectId, orderId, req));
    }

    @PostMapping("/orders/{orderId}/issue")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Award the order: commits its amount on the project. A supplier with missing or expired documents needs an override reason, which is logged")
    public ResponseEntity<ApiResponse<OrderDetail>> issue(@PathVariable UUID projectId, @PathVariable UUID orderId,
                                                          @Valid @RequestBody(required = false) IssueRequest req) {
        return ok(service.issue(tenant(), projectId, orderId, req == null ? null : req.overrideReason(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/orders/{orderId}/complete")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Mark the order complete: unclaimed work is released from the commitment, retention not yet released stays")
    public ResponseEntity<ApiResponse<OrderDetail>> complete(@PathVariable UUID projectId, @PathVariable UUID orderId) {
        return ok(service.complete(tenant(), projectId, orderId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @PostMapping("/orders/{orderId}/cancel")
    @PreAuthorize(APPROVE)
    public ResponseEntity<ApiResponse<OrderDetail>> cancel(@PathVariable UUID projectId, @PathVariable UUID orderId) {
        return ok(service.cancel(tenant(), projectId, orderId, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    @GetMapping("/orders/{orderId}/retention")
    @PreAuthorize(READ)
    @Operation(summary = "Retention held on an order, released so far, and still available")
    public ResponseEntity<ApiResponse<SubcontractRetentionDtos.RetentionView>> retention(@PathVariable UUID projectId, @PathVariable UUID orderId) {
        return ok(retention.view(tenant(), projectId, orderId));
    }

    @PostMapping("/orders/{orderId}/retention/release")
    @PreAuthorize(APPROVE)
    @Operation(summary = "Release part of the retention: makes a draft AP bill and takes the amount off the commitment")
    public ResponseEntity<ApiResponse<SubcontractRetentionDtos.RetentionView>> release(@PathVariable UUID projectId, @PathVariable UUID orderId,
                                                                                       @Valid @RequestBody SubcontractRetentionDtos.ReleaseRequest req) {
        return ok(retention.release(tenant(), projectId, orderId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName()));
    }

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success("Success", body)); }
    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
