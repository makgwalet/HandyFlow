package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyAssessmentService;
import za.co.handyflow.platform.recruitmentagency.dto.AssessmentDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** Assessments of a candidate. Reading needs the candidate permission (background checks are sensitive); writing needs manage. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency assessments", description = "Skills tests, psychometrics, reference and background checks")
public class RecruitmentAgencyAssessmentController {

    private static final String READ = "hasAnyAuthority('RECRUITMENTAGENCY_CANDIDATE_READ','RECRUITMENTAGENCY_ADMIN')";
    private static final String MANAGE = "hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')";

    private final RecruitmentAgencyAssessmentService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/candidates/{candidateId}/assessments")
    @PreAuthorize(READ)
    public ResponseEntity<ApiResponse<List<AssessmentResponse>>> list(@PathVariable UUID candidateId) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), candidateId)));
    }

    @PostMapping("/candidates/{candidateId}/assessments")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<AssessmentResponse>> create(@PathVariable UUID candidateId, @Valid @RequestBody AssessmentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Assessment saved",
                service.create(TenantContext.getTenantIdAsObject(), candidateId, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PutMapping("/assessments/{id}")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<AssessmentResponse>> update(@PathVariable UUID id, @Valid @RequestBody AssessmentRequest req) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("Assessment saved", service.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping(value = "/assessments/{id}/file", consumes = "multipart/form-data")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<AssessmentResponse>> uploadFile(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("recruitmentagency");
        return ResponseEntity.ok(ApiResponse.success("File saved", service.uploadFile(TenantContext.getTenantIdAsObject(), id, file,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/assessments/{id}/file")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> downloadFile(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        var file = service.downloadFile(TenantContext.getTenantIdAsObject(), id);
        String name = file.fileName() != null ? file.fileName().replaceAll("[\\r\\n\"\\\\]", "_") : "assessment-result";
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Type", file.contentType() != null ? file.contentType() : "application/octet-stream")
                .body(file.content());
    }
}
