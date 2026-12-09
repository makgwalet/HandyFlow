package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.DuplicateService;
import za.co.handyflow.platform.debtcollection.application.internal.DuplicateService.Overview;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/debtcollection/cases")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Possible duplicates")
public class DuplicateController {

    private final DuplicateService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/possible-duplicates")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Open cases that may be the same debtor (shared customer, email, phone or name). Read-only: nothing is merged or changed")
    public ResponseEntity<ApiResponse<Overview>> possibleDuplicates() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.possibleDuplicates(TenantContext.getTenantIdAsObject())));
    }
}
