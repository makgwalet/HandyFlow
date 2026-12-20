package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyAgencyService;
import za.co.handyflow.platform.property.application.internal.PropertyAgencyService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Agency edition for staff: mandates, trust reconciliation, audit pack and auditor links (PR-31). Under /owners/... so it sits with the owner routes. */
@RestController
@RequestMapping("/api/v1/property/owners/agency")
@RequiredArgsConstructor
@Tag(name = "Property agency")
public class PropertyAgencyController {

    private final PropertyAgencyService service;
    private final FeatureGuard featureGuard;

    public record EndRequest(LocalDate on, String reason) {}
    public record SignRequest(String note) {}

    private static UUID user() { try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; } }

    @GetMapping("/mandates")
    @PreAuthorize("hasAnyAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Mandate>>> mandates() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.mandates(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/mandates")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Mandate>>> addMandate(@RequestBody MandateRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.addMandate(TenantContext.getTenantIdAsObject(), r, user())));
    }

    @PostMapping("/mandates/{id}/end")
    @PreAuthorize("hasAnyAuthority('PROPERTY_MANAGE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Mandate>>> end(@PathVariable UUID id, @RequestBody EndRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.endMandate(TenantContext.getTenantIdAsObject(), id, r.on(), r.reason())));
    }

    @GetMapping("/trust-recs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Rec>>> recs() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.recs(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/trust-recs")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Rec>> prepare(@RequestBody RecRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.prepare(TenantContext.getTenantIdAsObject(), r, user())));
    }

    @PostMapping("/trust-recs/{id}/sign-off")
    @PreAuthorize("hasAnyAuthority('PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Rec>> sign(@PathVariable UUID id, @RequestBody SignRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.signOff(TenantContext.getTenantIdAsObject(), id, r.note(), user())));
    }

    @GetMapping("/audit-pack")
    @PreAuthorize("hasAnyAuthority('PROPERTY_FINANCE','PROPERTY_APPROVE','PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Pack>> pack(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.pack(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/auditor-links")
    @PreAuthorize("hasAnyAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<AuditorLink>>> links() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.links(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/auditor-links")
    @PreAuthorize("hasAnyAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<List<AuditorLink>>> invite(@RequestBody AuditorLinkRequest r) {
        featureGuard.requireModule("property");
        service.inviteAuditor(TenantContext.getTenantIdAsObject(), r, user());
        return ResponseEntity.ok(ApiResponse.success(service.links(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/auditor-links/{id}/revoke")
    @PreAuthorize("hasAnyAuthority('PROPERTY_ADMIN')")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> revoke(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        service.revoke(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success(Map.of("revoked", true)));
    }
}
