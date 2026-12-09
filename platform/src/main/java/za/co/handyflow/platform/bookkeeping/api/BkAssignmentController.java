package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkAssignmentService;
import za.co.handyflow.platform.bookkeeping.dto.BkAssignmentDtos.AssignRequest;
import za.co.handyflow.platform.bookkeeping.dto.BkAssignmentDtos.Assignment;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/clients/{clientId}/assignments")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - client team", description = "Who works on this client")
public class BkAssignmentController {

    private final BkAssignmentService assignments;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<List<Assignment>>> list(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(assignments.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('BOOKKEEPING_ASSIGN')")
    public ResponseEntity<ApiResponse<Assignment>> assign(@PathVariable UUID clientId, @RequestBody AssignRequest request) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Assigned", assignments.assign(TenantContext.getTenantIdAsObject(), clientId,
                request.userId(), request.role(), TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/{assignmentId}")
    @PreAuthorize("hasAuthority('BOOKKEEPING_ASSIGN')")
    public ResponseEntity<ApiResponse<Void>> unassign(@PathVariable UUID clientId, @PathVariable UUID assignmentId) {
        featureGuard.requireModule("bookkeeping");
        assignments.unassign(TenantContext.getTenantIdAsObject(), clientId, assignmentId);
        return ResponseEntity.ok(ApiResponse.success("Removed", null));
    }
}
