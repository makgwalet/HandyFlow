package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyMatchingService;
import za.co.handyflow.platform.recruitmentagency.dto.RoleMatchDtos.RoleMatches;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency/requisitions/{requisitionId}")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency", description = "Suggested candidates for a role")
public class RecruitmentAgencyMatchingController {

    private final RecruitmentAgencyMatchingService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/matches")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')")
    @Operation(summary = "The best matching active candidates for a role, with the reasons")
    public ResponseEntity<ApiResponse<RoleMatches>> matches(@PathVariable UUID requisitionId,
                                                            @RequestParam(required = false) Integer limit) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.matchesFor(TenantContext.getTenantIdAsObject(), requisitionId, limit)));
    }
}
