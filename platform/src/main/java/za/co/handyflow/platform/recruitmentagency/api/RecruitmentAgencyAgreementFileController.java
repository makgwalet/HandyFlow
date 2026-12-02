package za.co.handyflow.platform.recruitmentagency.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.recruitmentagency.application.internal.RecruitmentAgencyAgreementFileService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Map;
import java.util.UUID;

/** The signed copy of a client agreement. */
@RestController
@RequestMapping("/api/v1/recruitment-agency")
@RequiredArgsConstructor
@Tag(name = "Recruitment Agency agreement files", description = "Upload and open the signed copy of a client agreement")
public class RecruitmentAgencyAgreementFileController {

    private final RecruitmentAgencyAgreementFileService service;
    private final FeatureGuard featureGuard;

    @PostMapping(value = "/agreements/{id}/signed-copy", consumes = "multipart/form-data")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, String>>> upload(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("recruitmentagency");
        String name = service.uploadSignedCopy(TenantContext.getTenantIdAsObject(), id, file,
                TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName());
        return ResponseEntity.ok(ApiResponse.success("Signed copy saved", Map.of("fileName", name)));
    }

    @GetMapping("/agreements/{id}/signed-copy")
    @PreAuthorize("hasAnyAuthority('RECRUITMENTAGENCY_READ','RECRUITMENTAGENCY_MANAGE','RECRUITMENTAGENCY_ADMIN')")
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        featureGuard.requireModule("recruitmentagency");
        var file = service.downloadSignedCopy(TenantContext.getTenantIdAsObject(), id);
        String name = file.fileName() != null ? file.fileName().replaceAll("[\\r\\n\"\\\\]", "_") : "signed-agreement";
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Type", file.contentType() != null ? file.contentType() : "application/octet-stream")
                .body(file.content());
    }
}
