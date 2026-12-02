package za.co.handyflow.platform.creative.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.creative.application.internal.CreativeBriefService;
import za.co.handyflow.platform.creative.application.internal.CreativeEnquiryService;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/creative")
@RequiredArgsConstructor
@Tag(name = "Creative Studio", description = "Enquiries and structured briefs")
public class CreativeEnquiryController {

    private final CreativeEnquiryService enquiries;
    private final CreativeBriefService briefs;
    private final FeatureGuard featureGuard;

    @GetMapping("/enquiries")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "List enquiries; filter by status NEW, CONVERTED or LOST")
    public ResponseEntity<ApiResponse<Page<EnquiryResponse>>> list(@RequestParam(required = false) String status, Pageable pageable) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(enquiries.list(TenantContext.getTenantIdAsObject(), status, pageable)));
    }

    @GetMapping("/enquiries/{id}")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    public ResponseEntity<ApiResponse<EnquiryResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(enquiries.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/enquiries")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<EnquiryResponse>> create(@Valid @RequestBody EnquiryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.status(201).body(ApiResponse.success("Enquiry created",
                enquiries.create(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), req)));
    }

    @PutMapping("/enquiries/{id}")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<EnquiryResponse>> update(@PathVariable UUID id, @Valid @RequestBody EnquiryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(enquiries.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/enquiries/{id}/convert")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_PRODUCE','CREATIVE_CLIENT')")
    @Operation(summary = "Turn a new enquiry into a job (the response carries the job id)")
    public ResponseEntity<ApiResponse<EnquiryResponse>> convert(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success("Job created",
                enquiries.convert(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/enquiries/{id}/lost")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<EnquiryResponse>> lost(@PathVariable UUID id, @Valid @RequestBody LostEnquiryRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(enquiries.markLost(TenantContext.getTenantIdAsObject(), id, req.reason())));
    }

    @PostMapping("/enquiries/{id}/reopen")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_CLIENT')")
    public ResponseEntity<ApiResponse<EnquiryResponse>> reopen(@PathVariable UUID id) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(enquiries.reopen(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/jobs/{jobId}/brief")
    @PreAuthorize("hasAuthority('CREATIVE_READ')")
    @Operation(summary = "The job's structured brief, with which required fields are still empty")
    public ResponseEntity<ApiResponse<BriefResponse>> getBrief(@PathVariable UUID jobId) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(briefs.get(TenantContext.getTenantIdAsObject(), jobId)));
    }

    @PutMapping("/jobs/{jobId}/brief")
    @PreAuthorize("hasAnyAuthority('CREATIVE_MANAGE','CREATIVE_CLIENT')")
    @Operation(summary = "Save the whole structured brief; a field left empty is cleared")
    public ResponseEntity<ApiResponse<BriefResponse>> saveBrief(@PathVariable UUID jobId, @Valid @RequestBody BriefRequest req) {
        featureGuard.requireModule("creative");
        return ResponseEntity.ok(ApiResponse.success(briefs.save(TenantContext.getTenantIdAsObject(), jobId, req, TenantContext.getCurrentUserId())));
    }
}
