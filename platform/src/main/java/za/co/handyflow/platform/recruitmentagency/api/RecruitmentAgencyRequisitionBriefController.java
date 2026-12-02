package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyRequisitionBriefService;
import za.co.handyflow.platform.recruitmentagency.dto.RequisitionBriefDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/recruitment-agency/requisitions")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency", description = "Role brief and advert wording check")
public class RecruitmentAgencyRequisitionBriefController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyRequisitionBriefService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/brief")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Open a role with its full brief")
    public ResponseEntity<ApiResponse<BriefResponse>> create(@Valid @RequestBody BriefRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Role created",
                service.create(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserName())));
    }

    @GetMapping("/{id}/brief")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<BriefResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/{id}/brief")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Save a role's full brief")
    public ResponseEntity<ApiResponse<BriefResponse>> update(@PathVariable UUID id, @Valid @RequestBody BriefRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Role saved",
                service.update(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/advert-check")
    @PreAuthorize(MANAGE)
    @Operation(summary = "Check a role's completeness and advert wording without saving it")
    public ResponseEntity<ApiResponse<CheckResponse>> check(@RequestParam(required = false) UUID requisitionId,
                                                            @Valid @RequestBody BriefRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.check(TenantContext.getTenantIdAsObject(), req, requisitionId)));
    }
}
