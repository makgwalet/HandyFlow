package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService;
import za.co.handyflow.platform.property.application.internal.PropertyLeaseSigningService.SigningView;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Map;
import java.util.UUID;

/** Staff side of lease signing (PR-16): prepare the document, send the signing link, withdraw, and download the PDFs. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property lease signing")
public class PropertyLeaseSigningController {

    private final PropertyLeaseSigningService service;
    private final FeatureGuard featureGuard;

    public record PrepareRequest(String amendmentNote) {}
    public record VoidRequest(String reason) {}
    public record TermsRequest(String text) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/leases/{leaseId}/signing")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<SigningView>> view(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject(), leaseId)));
    }

    @PostMapping("/leases/{leaseId}/signing/prepare")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE')")
    @Operation(summary = "Prepare the lease document (or an amendment) from the lease and the company's lease terms")
    public ResponseEntity<ApiResponse<SigningView>> prepare(@PathVariable UUID leaseId, @RequestBody(required = false) PrepareRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.prepare(TenantContext.getTenantIdAsObject(), leaseId, req == null ? null : req.amendmentNote(), user())));
    }

    @PostMapping("/leases/{leaseId}/signing/invite")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE')")
    @Operation(summary = "Send (or resend) the signing link to whoever signs next. A resend cancels the earlier link.")
    public ResponseEntity<ApiResponse<SigningView>> invite(@PathVariable UUID leaseId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.invite(TenantContext.getTenantIdAsObject(), leaseId, user())));
    }

    @PostMapping("/leases/{leaseId}/signing/void")
    @PreAuthorize("hasAnyAuthority('PROPERTY_LEASE','PROPERTY_MANAGE')")
    public ResponseEntity<ApiResponse<SigningView>> voidOpen(@PathVariable UUID leaseId, @RequestBody(required = false) VoidRequest req) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.voidOpen(TenantContext.getTenantIdAsObject(), leaseId, req == null ? null : req.reason(), user())));
    }

    @GetMapping(value = "/leases/{leaseId}/signing/documents/{docId}/preview", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> preview(@PathVariable UUID leaseId, @PathVariable UUID docId) {
        featureGuard.requireModule("property");
        return pdf(service.previewPdf(TenantContext.getTenantIdAsObject(), docId), "Lease preview.pdf");
    }

    @GetMapping(value = "/leases/{leaseId}/signing/executed", produces = "application/pdf")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<byte[]> executed(@PathVariable UUID leaseId, @RequestParam(required = false) Integer version) {
        featureGuard.requireModule("property");
        return pdf(service.executedPdf(TenantContext.getTenantIdAsObject(), leaseId, version), "Signed lease.pdf");
    }

    @GetMapping("/lease-terms")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<Map<String, String>>> terms() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(Map.of("text", service.leaseTerms(TenantContext.getTenantIdAsObject()))));
    }

    @PutMapping("/lease-terms")
    @PreAuthorize("hasAuthority('PROPERTY_SETUP')")
    @Operation(summary = "The company's own lease terms, printed in every lease document. Changing them never changes a signed lease.")
    public ResponseEntity<ApiResponse<Map<String, String>>> saveTerms(@RequestBody TermsRequest req) {
        featureGuard.requireModule("property");
        service.saveLeaseTerms(TenantContext.getTenantIdAsObject(), req.text());
        return ResponseEntity.ok(ApiResponse.success(Map.of("text", req.text() == null ? "" : req.text())));
    }

    static ResponseEntity<byte[]> pdf(byte[] bytes, String name) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + name + "\"").contentType(MediaType.APPLICATION_PDF).body(bytes);
    }
}
