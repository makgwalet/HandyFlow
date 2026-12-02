package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyCandidateDataService;
import za.co.handyflow.platform.recruitmentagency.dto.DataRequestDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A candidate's own CV upload and erasure request (portal side, under /portal/candidate), and the agency's queue for answering erasure
 * requests (staff side). Portal calls need a portal login; each is tied to the candidate's own active access grant.
 */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency candidate data", description = "Candidate CV upload and erasure requests")
public class RecruitmentAgencyCandidateDataController {

    private final RecruitmentAgencyCandidateDataService service;
    private final FeatureGuard featureGuard;

    // ── Portal ───────────────────────────────────────────────────────────────

    @PostMapping(value = "/portal/candidate/{grantId}/cv", consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadMyCv(@PathVariable UUID grantId, @RequestParam("file") MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success("CV saved", Map.of("fileName", service.uploadMyCv(me(), grantId, file))));
    }

    @PostMapping("/portal/candidate/{grantId}/erasure-request")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyErasureRequest>> askErasure(@PathVariable UUID grantId, @Valid @RequestBody AskErasureRequest req) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Request sent", service.askErasure(me(), grantId, req.reason())));
    }

    @GetMapping("/portal/candidate/{grantId}/erasure-request")
    @PreAuthorize("hasAuthority('PORTAL_USER')")
    public ResponseEntity<ApiResponse<MyErasureRequest>> myErasure(@PathVariable UUID grantId) {
        return ResponseEntity.ok(ApiResponse.success(service.myErasure(me(), grantId)));
    }

    // ── Agency ───────────────────────────────────────────────────────────────

    @GetMapping("/erasure-requests")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ErasureRequestRow>>> list() {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/erasure-requests/{id}/complete")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ErasureRequestRow>> complete(@PathVariable UUID id, @Valid @RequestBody DecideErasureRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Details erased", service.complete(TenantContext.getTenantIdAsObject(), id, req.note(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/erasure-requests/{id}/refuse")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ErasureRequestRow>> refuse(@PathVariable UUID id, @Valid @RequestBody DecideErasureRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Request refused", service.refuse(TenantContext.getTenantIdAsObject(), id, req.note(),
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    private static UUID me() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getName());
    }
}
