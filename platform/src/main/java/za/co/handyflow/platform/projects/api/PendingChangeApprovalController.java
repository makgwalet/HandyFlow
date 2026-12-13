package za.co.handyflow.platform.projects.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.projects.application.internal.PendingChangeApprovalService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** Change orders waiting for approval, across the projects you can see. A special (non-project) route: the service limits it to what the person may see. */
@RestController
@RequestMapping("/api/v1/projects/change-order-approvals")
@RequiredArgsConstructor
@Tag(name = "Change orders")
public class PendingChangeApprovalController {

    private final PendingChangeApprovalService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PM_APPROVE')")
    @Operation(summary = "Submitted change orders waiting for an approver")
    public ResponseEntity<ApiResponse<List<PendingChangeApprovalService.Pending>>> list() {
        return ResponseEntity.ok(ApiResponse.success("Success", service.forApprover(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId())));
    }
}
