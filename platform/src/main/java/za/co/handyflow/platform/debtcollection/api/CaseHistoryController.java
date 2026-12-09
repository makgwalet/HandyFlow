package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.CaseHistoryService;
import za.co.handyflow.platform.debtcollection.application.internal.CaseHistoryService.HistoryEvent;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/debtcollection/cases")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Case history")
public class CaseHistoryController {

    private final CaseHistoryService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/{caseId}/history")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Everything recorded on this case, newest first: case changes, notices, handovers and promises to pay. Read-only")
    public ResponseEntity<ApiResponse<List<HistoryEvent>>> history(@PathVariable UUID caseId) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.history(TenantContext.getTenantIdAsObject(), caseId)));
    }
}
