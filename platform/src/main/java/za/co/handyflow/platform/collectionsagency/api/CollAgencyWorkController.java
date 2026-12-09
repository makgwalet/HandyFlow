package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyWorkService.Overview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/collections-agency")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - My Work")
public class CollAgencyWorkController {

    private final CollAgencyWorkService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/my-work")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Accounts that need attention today and why: open disputes, broken or due promises, never contacted, no recent contact. scope=mine shows the accounts assigned to your collector profile; scope=all shows every account. Computed, nothing stored")
    public ResponseEntity<ApiResponse<Overview>> myWork(@RequestParam(defaultValue = "mine") String scope, @RequestParam(defaultValue = "14") int staleDays) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.overview(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(),
                !"all".equalsIgnoreCase(scope), staleDays, LocalDate.now())));
    }
}
