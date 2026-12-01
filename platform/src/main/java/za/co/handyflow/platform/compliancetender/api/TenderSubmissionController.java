package za.co.handyflow.platform.compliancetender.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.compliancetender.application.internal.TenderSubmissionService;
import za.co.handyflow.platform.compliancetender.dto.FailTenderSubmissionRequest;
import za.co.handyflow.platform.compliancetender.dto.RecordTenderSubmissionRequest;
import za.co.handyflow.platform.compliancetender.dto.TenderSubmissionResponse;
import za.co.handyflow.platform.evidence.application.EvidenceFacade.DownloadedEvidence;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/compliance")
@RequiredArgsConstructor
@Tag(name = "Compliance - Tender submissions", description = "How and where a tender was handed in, and the proof it arrived")
public class TenderSubmissionController {

    private final TenderSubmissionService submissionService;
    private final FeatureGuard featureGuard;

    @GetMapping("/tenders/{id}/submissions")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_READ','COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "The submission records for a tender, newest first")
    public ResponseEntity<ApiResponse<List<TenderSubmissionResponse>>> list(@PathVariable UUID id) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success(submissionService.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/tenders/{id}/submissions")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "Record how and where the tender was handed in (the tender must already be marked Submitted)")
    public ResponseEntity<ApiResponse<TenderSubmissionResponse>> record(@PathVariable UUID id, @Valid @RequestBody RecordTenderSubmissionRequest request) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Submission recorded",
                submissionService.record(TenantContext.getTenantIdAsObject(), id, request, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping(value = "/tender-submissions/{submissionId}/receipt", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "Attach the issuer's receipt (PDF, PNG or JPEG, up to 10 MB) and confirm the submission")
    public ResponseEntity<ApiResponse<TenderSubmissionResponse>> confirmReceipt(@PathVariable UUID submissionId,
                                                                               @RequestParam(required = false) String confirmationNumber,
                                                                               @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success("Receipt confirmed", submissionService.confirmReceipt(TenantContext.getTenantIdAsObject(), submissionId,
                file, confirmationNumber, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/tender-submissions/{submissionId}/fail")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "Mark a submission that did not go through, with the reason")
    public ResponseEntity<ApiResponse<TenderSubmissionResponse>> fail(@PathVariable UUID submissionId, @Valid @RequestBody FailTenderSubmissionRequest request) {
        featureGuard.requireModule("compliancetender");
        return ResponseEntity.ok(ApiResponse.success("Submission marked as failed",
                submissionService.markFailed(TenantContext.getTenantIdAsObject(), submissionId, request.reason())));
    }

    @GetMapping("/tender-submissions/{submissionId}/receipt")
    @PreAuthorize("hasAnyAuthority('COMPLIANCE_READ','COMPLIANCE_MANAGE','COMPLIANCE_ADMIN')")
    @Operation(summary = "Download the receipt file")
    public ResponseEntity<byte[]> downloadReceipt(@PathVariable UUID submissionId) {
        featureGuard.requireModule("compliancetender");
        DownloadedEvidence file = submissionService.downloadReceipt(TenantContext.getTenantIdAsObject(), submissionId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .contentType(MediaType.parseMediaType(file.contentType() == null ? "application/octet-stream" : file.contentType()))
                .body(file.content());
    }
}
