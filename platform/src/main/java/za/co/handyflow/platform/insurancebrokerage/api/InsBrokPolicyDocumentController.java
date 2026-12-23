package za.co.handyflow.platform.insurancebrokerage.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokPolicyDocumentService;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokPolicyDocumentService.Doc;
import za.co.handyflow.platform.insurancebrokerage.application.internal.InsBrokPolicyDocumentService.Download;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Files kept against a policy. Reading needs read, manage or admin; adding, sharing and removing need manage or admin. Limited to clients the caller may see. */
@RestController
@RequestMapping("/api/v1/insurance-brokerage/policies/{policyId}/documents")
@RequiredArgsConstructor
@Tag(name = "Insurance Brokerage - Policy documents")
public class InsBrokPolicyDocumentController {

    public record ShareRequest(boolean shared) {}

    private final InsBrokPolicyDocumentService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "A policy's files")
    public ResponseEntity<ApiResponse<List<Doc>>> list(@PathVariable UUID policyId) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(service.list(TenantContext.getTenantIdAsObject(), policyId)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Adds a file to a policy. It is private until shared with the client")
    public ResponseEntity<ApiResponse<Doc>> upload(@PathVariable UUID policyId, @RequestParam String docType, @RequestParam("file") MultipartFile file) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success("File added", service.upload(TenantContext.getTenantIdAsObject(), policyId, docType, file)));
    }

    @GetMapping("/{docId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_READ','INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Downloads a file")
    public ResponseEntity<byte[]> download(@PathVariable UUID policyId, @PathVariable UUID docId) {
        featureGuard.requireModule("insurancebrokerage");
        return file(service.download(TenantContext.getTenantIdAsObject(), policyId, docId));
    }

    @PutMapping("/{docId}/shared")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Shares a file with the client's private link, or takes it back")
    public ResponseEntity<ApiResponse<Doc>> share(@PathVariable UUID policyId, @PathVariable UUID docId, @RequestBody ShareRequest req) {
        featureGuard.requireModule("insurancebrokerage");
        return ResponseEntity.ok(ApiResponse.success(service.setShared(TenantContext.getTenantIdAsObject(), policyId, docId, req.shared())));
    }

    @DeleteMapping("/{docId}")
    @PreAuthorize("hasAnyAuthority('INSURANCEBROKERAGE_MANAGE','INSURANCEBROKERAGE_ADMIN')")
    @Operation(summary = "Removes a file")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable UUID policyId, @PathVariable UUID docId) {
        featureGuard.requireModule("insurancebrokerage");
        service.delete(TenantContext.getTenantIdAsObject(), policyId, docId);
        return ResponseEntity.ok(ApiResponse.success("File removed", null));
    }

    /** A file always downloads (never opens in the page), is never sniffed and never cached. */
    static ResponseEntity<byte[]> file(Download d) {
        MediaType type;
        try { type = d.contentType() == null || d.contentType().isBlank() ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(d.contentType()); }
        catch (RuntimeException e) { type = MediaType.APPLICATION_OCTET_STREAM; }
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(d.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").header("Cache-Control", "no-store").body(d.bytes());
    }
}
