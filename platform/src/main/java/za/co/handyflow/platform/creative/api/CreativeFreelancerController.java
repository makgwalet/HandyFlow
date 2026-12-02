package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeFreelancerService;
import za.co.handyflow.platform.creative.application.internal.CreativeService;
import za.co.handyflow.platform.creative.dto.FreelancerDocumentRequest;
import za.co.handyflow.platform.creative.dto.FreelancerEntryRequest;
import za.co.handyflow.platform.creative.dto.FreelancerRequest;
import za.co.handyflow.platform.creative.dto.FreelancersResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Freelancers on a job. They are cost records, not users. Money and rates are finance's: every call needs CREATIVE_FINANCE. */
@RestController
@RequestMapping("/api/v1/creative/jobs/{jobId}/freelancers")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Freelancer cost on a job")
public class CreativeFreelancerController {

    private final CreativeFreelancerService freelancers;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "The job's freelancers, their entries, documents and cost (excluding VAT)")
    public ResponseEntity<ApiResponse<FreelancersResponse>> get(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.get(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> add(@PathVariable UUID jobId, @Valid @RequestBody FreelancerRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(freelancers.add(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> update(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody FreelancerRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.update(TenantContext.getTenantIdAsObject(), jobId, id, req)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Remove a freelancer who has no entries")
    public ResponseEntity<ApiResponse<FreelancersResponse>> delete(@PathVariable UUID jobId, @PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.delete(TenantContext.getTenantIdAsObject(), jobId, id)));
    }

    @PostMapping("/{id}/entries")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> addEntry(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody FreelancerEntryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(freelancers.addEntry(TenantContext.getTenantIdAsObject(), jobId, id, req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/{id}/entries/{entryId}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> updateEntry(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID entryId,
                                                                         @Valid @RequestBody FreelancerEntryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.updateEntry(TenantContext.getTenantIdAsObject(), jobId, id, entryId, req)));
    }

    @DeleteMapping("/{id}/entries/{entryId}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> deleteEntry(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID entryId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.deleteEntry(TenantContext.getTenantIdAsObject(), jobId, id, entryId)));
    }

    @PostMapping("/{id}/entries/{entryId}/approve")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Approve an entry: it then counts towards the job's cost at today's rate")
    public ResponseEntity<ApiResponse<FreelancersResponse>> approve(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID entryId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.approveEntry(TenantContext.getTenantIdAsObject(), jobId, id, entryId, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/entries/{entryId}/reopen")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> reopen(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID entryId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.reopenEntry(TenantContext.getTenantIdAsObject(), jobId, id, entryId)));
    }

    @PostMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    @Operation(summary = "Attach a supporting document (their invoice or timesheet): PDF or image")
    public ResponseEntity<ApiResponse<FreelancersResponse>> addDocument(@PathVariable UUID jobId, @PathVariable UUID id, @Valid @RequestBody FreelancerDocumentRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success(freelancers.addDocument(TenantContext.getTenantIdAsObject(), jobId, id, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/{id}/documents/{documentId}/file")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<byte[]> documentFile(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID documentId) {
        featureGuard.requireModule("creative");
        CreativeService.ProofFile file = freelancers.documentFile(TenantContext.getTenantIdAsObject(), jobId, id, documentId);
        ContentDisposition disposition = ContentDisposition.attachment().filename(file.fileName(), java.nio.charset.StandardCharsets.UTF_8).build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .body(file.content());
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    @PreAuthorize("hasAuthority('CREATIVE_FINANCE')")
    public ResponseEntity<ApiResponse<FreelancersResponse>> deleteDocument(@PathVariable UUID jobId, @PathVariable UUID id, @PathVariable UUID documentId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(freelancers.deleteDocument(TenantContext.getTenantIdAsObject(), jobId, id, documentId)));
    }
}
