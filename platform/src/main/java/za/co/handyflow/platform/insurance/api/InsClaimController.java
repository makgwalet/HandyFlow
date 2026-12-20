package za.co.handyflow.platform.insurance.api;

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
import za.co.handyflow.platform.insurance.application.internal.InsClaimService;
import za.co.handyflow.platform.insurance.application.internal.InsPolicyDetailService;
import za.co.handyflow.platform.insurance.dto.InsClaimDtos.*;
import za.co.handyflow.platform.insurance.dto.InsDetailDtos.DocumentResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Claims. See {@link InsPermissions}: plain INSURANCE_READ does not show claims. */
@RestController
@RequestMapping("/api/v1/insurance/claims")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Insurance claims")
public class InsClaimController {

    private final InsClaimService service;
    private final FeatureGuard featureGuard;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<ApiResponse<List<ClaimSummary>>> list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID policyId,
                                                                @RequestParam(required = false) String search) {
        featureGuard.requireModule("insurance");
        return ok(service.list(TenantContext.getTenantIdAsObject(), status, policyId, search));
    }

    @GetMapping("/totals")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<ApiResponse<ClaimTotals>> totals() {
        featureGuard.requireModule("insurance");
        return ok(service.totals(TenantContext.getTenantIdAsObject()));
    }

    @GetMapping("/{id}")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<ApiResponse<ClaimResponse>> get(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.get(TenantContext.getTenantIdAsObject(), id));
    }

    @GetMapping("/{id}/events")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<ApiResponse<List<ClaimEventResponse>>> events(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.events(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<ClaimResponse>> create(@Valid @RequestBody CreateClaimRequest req) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Claim opened", service.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<ClaimResponse>> update(@PathVariable UUID id, @Valid @RequestBody UpdateClaimRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.update(TenantContext.getTenantIdAsObject(), id, req));
    }

    @PostMapping("/{id}/transition")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<ClaimResponse>> transition(@PathVariable UUID id, @Valid @RequestBody TransitionRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.transition(TenantContext.getTenantIdAsObject(), id, req));
    }

    @PostMapping("/{id}/notes")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<Void>> note(@PathVariable UUID id, @Valid @RequestBody NoteRequest req) {
        featureGuard.requireModule("insurance");
        service.addNote(TenantContext.getTenantIdAsObject(), id, req.text());
        return ResponseEntity.ok(ApiResponse.success("Note added", null));
    }

    @PostMapping("/{id}/assets")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<ClaimResponse>> addAsset(@PathVariable UUID id, @Valid @RequestBody ClaimAssetRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.addAsset(TenantContext.getTenantIdAsObject(), id, req));
    }

    @DeleteMapping("/{id}/assets/{assetRowId}")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<ClaimResponse>> removeAsset(@PathVariable UUID id, @PathVariable UUID assetRowId) {
        featureGuard.requireModule("insurance");
        return ok(service.removeAsset(TenantContext.getTenantIdAsObject(), id, assetRowId));
    }

    @GetMapping("/{id}/documents")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<ApiResponse<List<DocumentResponse>>> documents(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        return ok(service.documents(TenantContext.getTenantIdAsObject(), id));
    }

    @PostMapping(value = "/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<DocumentResponse>> upload(@PathVariable UUID id, @RequestParam("docType") String docType, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Document added", service.upload(TenantContext.getTenantIdAsObject(), id, docType, file)));
    }

    @GetMapping("/{id}/documents/{docId}/download")
    @PreAuthorize(InsPermissions.CLAIM_READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id, @PathVariable UUID docId) {
        featureGuard.requireModule("insurance");
        InsPolicyDetailService.Download d = service.download(TenantContext.getTenantIdAsObject(), id, docId);
        MediaType type = MediaType.APPLICATION_OCTET_STREAM;
        try { if (d.contentType() != null) type = MediaType.parseMediaType(d.contentType()); } catch (RuntimeException ignored) { /* keep octet-stream */ }
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(d.bytes());
    }

    @DeleteMapping("/{id}/documents/{docId}")
    @PreAuthorize(InsPermissions.CLAIM_MANAGE)
    public ResponseEntity<ApiResponse<Void>> deleteDocument(@PathVariable UUID id, @PathVariable UUID docId) {
        featureGuard.requireModule("insurance");
        service.deleteDocument(TenantContext.getTenantIdAsObject(), id, docId);
        return ResponseEntity.ok(ApiResponse.success("Document removed", null));
    }
}
