package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencySavedSearchService;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SaveSearchRequest;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SavedSearchResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Candidate filter sets shared across the agency. */
@RestController
@RequestMapping("/api/v1/recruitment-agency/saved-searches")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency saved searches", description = "Named candidate filter sets the whole agency can reuse")
public class RecruitmentAgencySavedSearchController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('RECRUITMENTAGENCY_PLACEMENT_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencySavedSearchService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<SavedSearchResponse>>> list() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<SavedSearchResponse>> save(@Valid @RequestBody SaveSearchRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Saved", service.save(TenantContext.getTenantIdAsObject(), req,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        service.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Deleted", null));
    }
}
