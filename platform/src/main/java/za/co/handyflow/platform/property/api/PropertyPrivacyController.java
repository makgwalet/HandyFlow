package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyPrivacyService;
import za.co.handyflow.platform.property.application.internal.PropertyPrivacyService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** POPIA tools for property tenants (PR-8): consent, personal data export, export log, retention and erasure. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property POPIA")
public class PropertyPrivacyController {

    private final PropertyPrivacyService service;
    private final FeatureGuard featureGuard;

    public record ConsentBody(@NotBlank String purpose, boolean given, @Size(max = 30) String source) {}

    private static za.co.handyflow.platform.shared.TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
    private static UUID user() { return TenantContext.getCurrentUserId(); }

    @GetMapping("/leases/{id}/consent")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<List<Consent>>> consents(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.consents(tenant(), id)));
    }

    @PostMapping("/leases/{id}/consent")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    public ResponseEntity<ApiResponse<Consent>> record(@PathVariable UUID id, @Valid @RequestBody ConsentBody b) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Recorded", service.recordConsent(tenant(), id, b.purpose(), b.given(), b.source(), user())));
    }

    @GetMapping("/leases/{id}/personal-data")
    @PreAuthorize("hasAuthority('PROPERTY_POPIA')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> export(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.exportSubject(tenant(), id, user())));
    }

    @PostMapping("/leases/{id}/erase")
    @PreAuthorize("hasAuthority('PROPERTY_POPIA')")
    public ResponseEntity<ApiResponse<Void>> erase(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        service.erase(tenant(), id, user());
        return ResponseEntity.ok(ApiResponse.success("Personal details removed", null));
    }

    @GetMapping("/popia/export-log")
    @PreAuthorize("hasAuthority('PROPERTY_POPIA')")
    public ResponseEntity<ApiResponse<List<ExportLogRow>>> log() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(service.exportLog(tenant())));
    }

    @PostMapping("/popia/retention/run")
    @PreAuthorize("hasAuthority('PROPERTY_POPIA')")
    public ResponseEntity<ApiResponse<RetentionResult>> retention() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Done", service.runRetention(tenant(), LocalDate.now(), user())));
    }
}
