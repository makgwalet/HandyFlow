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
import za.co.handyflow.platform.insurance.application.internal.InsCertificateService;
import za.co.handyflow.platform.insurance.application.internal.InsPolicyDetailService;
import za.co.handyflow.platform.insurance.dto.InsCertificateDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Certificates of insurance held for contractors and suppliers. */
@RestController
@RequestMapping("/api/v1/insurance/certificates")
@RequiredArgsConstructor
@Tag(name = "Insurance", description = "Contractor and supplier insurance certificates")
public class InsCertificateController {

    private final InsCertificateService service;
    private final FeatureGuard featureGuard;

    private static <T> ResponseEntity<ApiResponse<T>> ok(T body) { return ResponseEntity.ok(ApiResponse.success(body)); }

    @GetMapping
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<List<CertificateResponse>>> list(@RequestParam(required = false) String search, @RequestParam(required = false) String state, @RequestParam(required = false) String type) {
        featureGuard.requireModule("insurance");
        return ok(service.list(TenantContext.getTenantIdAsObject(), search, state, type));
    }

    @GetMapping("/totals")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<ApiResponse<Totals>> totals() {
        featureGuard.requireModule("insurance");
        return ok(service.totals(TenantContext.getTenantIdAsObject()));
    }

    @PostMapping
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<CertificateResponse>> create(@Valid @RequestBody CertificateRequest req) {
        featureGuard.requireModule("insurance");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Certificate added", service.create(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<CertificateResponse>> update(@PathVariable UUID id, @Valid @RequestBody CertificateRequest req) {
        featureGuard.requireModule("insurance");
        return ok(service.update(TenantContext.getTenantIdAsObject(), id, req));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        service.delete(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Certificate removed", null));
    }

    @PostMapping(value = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(InsPermissions.POLICY_MANAGE)
    public ResponseEntity<ApiResponse<CertificateResponse>> upload(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("insurance");
        return ok(service.upload(TenantContext.getTenantIdAsObject(), id, file));
    }

    @GetMapping("/{id}/file")
    @PreAuthorize(InsPermissions.POLICY_READ)
    public ResponseEntity<byte[]> download(@PathVariable UUID id) {
        featureGuard.requireModule("insurance");
        InsPolicyDetailService.Download d = service.download(TenantContext.getTenantIdAsObject(), id);
        MediaType type = MediaType.APPLICATION_OCTET_STREAM;
        try { if (d.contentType() != null) type = MediaType.parseMediaType(d.contentType()); } catch (RuntimeException ignored) { /* keep octet-stream */ }
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(d.bytes());
    }
}
