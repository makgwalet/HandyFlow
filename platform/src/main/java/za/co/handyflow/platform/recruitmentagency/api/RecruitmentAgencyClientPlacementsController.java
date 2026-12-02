package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyClientPlacementsService;
import za.co.handyflow.platform.recruitmentagency.dto.ClientPlacementDtos.ClientPlacementRow;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency/clients/{clientId}")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency", description = "Placements for one client")
public class RecruitmentAgencyClientPlacementsController {

    private final RecruitmentAgencyClientPlacementsService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/placements")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    @Operation(summary = "Everyone put forward to this client, with role, stage and invoice")
    public ResponseEntity<ApiResponse<List<ClientPlacementRow>>> placements(@PathVariable UUID clientId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.forClient(TenantContext.getTenantIdAsObject(), clientId)));
    }
}
