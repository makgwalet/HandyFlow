package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.CaseControlsService;
import za.co.handyflow.platform.debtcollection.application.internal.CaseControlsService.Allowed;
import za.co.handyflow.platform.debtcollection.application.internal.DebtCollectionCaseService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/debtcollection")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Case controls")
public class CaseControlsController {

    public record Settings(boolean controlledTransitions, boolean requireWriteOffApproval) {}

    private final CaseControlsService service;
    private final DebtCollectionCaseService caseService;
    private final FeatureGuard featureGuard;

    @GetMapping("/case-controls")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> get() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(new Settings(service.enabled(TenantContext.getTenantIdAsObject()), service.requireWriteOffApproval(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/case-controls")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Switch controlled manual status changes and two-person write-offs on or off. Both off (the default) keep everything as before")
    public ResponseEntity<ApiResponse<Settings>> put(@RequestBody Settings body) {
        featureGuard.requireModule("debtcollection");
        service.save(TenantContext.getTenantIdAsObject(), body.controlledTransitions(), body.requireWriteOffApproval(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/cases/{id}/allowed-statuses")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "The statuses a person may move this case to by hand")
    public ResponseEntity<ApiResponse<Allowed>> allowed(@PathVariable UUID id) {
        featureGuard.requireModule("debtcollection");
        var t = TenantContext.getTenantIdAsObject();
        return ResponseEntity.ok(ApiResponse.success(service.allowed(t, caseService.get(t, id))));
    }
}
