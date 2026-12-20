package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseRequestService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseRequestService.CreateRequest;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseRequestService.RequestRow;
import za.co.handyflow.platform.shared.ApiResponse;

import java.util.List;
import java.util.UUID;

/** A tenant asks to renew or end their lease (PR-19). The request does not change the lease. */
@RestController
@RequestMapping("/api/v1/property/portal/leases/{leaseId}/requests")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Property Tenant Portal requests")
public class PropPortalRequestController {

    private final PropertyLeaseRequestService service;

    private UUID user() { return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString()); }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RequestRow>>> mine(@PathVariable UUID leaseId) {
        return ResponseEntity.ok(ApiResponse.success(service.mine(user(), leaseId)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RequestRow>> create(@PathVariable UUID leaseId, @RequestBody CreateRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Request sent", service.create(user(), leaseId, req)));
    }

    @DeleteMapping("/{requestId}")
    public ResponseEntity<ApiResponse<Void>> withdraw(@PathVariable UUID leaseId, @PathVariable UUID requestId) {
        service.withdraw(user(), leaseId, requestId);
        return ResponseEntity.ok(ApiResponse.success("Withdrawn", null));
    }
}
