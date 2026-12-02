package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyApplicationService;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Candidates being considered for a role, before they are submitted to the client. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency applications", description = "Add, screen, shortlist and submit candidates for a role")
public class RecruitmentAgencyApplicationController {

    private final RecruitmentAgencyApplicationService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/requisitions/{requisitionId}/applications")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ApplicationResponse>>> list(@PathVariable UUID requisitionId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), requisitionId)));
    }

    @PostMapping("/requisitions/{requisitionId}/applications")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ApplicationResponse>> add(@PathVariable UUID requisitionId, @Valid @RequestBody AddApplicationRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Candidate added",
                service.add(TenantContext.getTenantIdAsObject(), requisitionId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/applications/{id}/screening")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ApplicationResponse>> screen(@PathVariable UUID id, @RequestBody ScreenApplicationRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Screening saved", service.screen(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/applications/{id}/move")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ApplicationResponse>> move(@PathVariable UUID id, @Valid @RequestBody MoveApplicationRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Application updated", service.move(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/applications/{id}/submit")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ApplicationResponse>> submit(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Candidate submitted",
                service.submit(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }
}
