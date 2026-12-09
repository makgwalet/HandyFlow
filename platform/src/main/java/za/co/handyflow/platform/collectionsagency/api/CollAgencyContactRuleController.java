package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules.Check;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactHoursRules.Settings;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyContactRuleService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.Instant;

/** Contact-hours rule: configuration (supervisor) and a check callers use before contacting a debtor. */
@RestController
@RequestMapping("/api/v1/collections-agency/contact-rules")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Contact hours")
public class CollAgencyContactRuleController {

    private final CollAgencyContactRuleService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> get() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Set the contact-hours rule (hours, Sunday, time zone, legal source). Off by default; counsel should confirm the values")
    public ResponseEntity<ApiResponse<Settings>> save(@RequestBody Settings body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Contact rule saved", service.save(TenantContext.getTenantIdAsObject(), body)));
    }

    @GetMapping("/check")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "May a debtor be contacted at this moment (default: now)? Returns allowed and the reason")
    public ResponseEntity<ApiResponse<Check>> check(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant at) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.check(TenantContext.getTenantIdAsObject(), at)));
    }

    @GetMapping("/out-of-hours")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Logged contacts whose recorded time falls outside the permitted hours (default: last 30 days). Empty while the rule is off")
    public ResponseEntity<ApiResponse<java.util.List<CollAgencyContactRuleService.OutOfHoursContact>>> outOfHours(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("collectionsagency");
        java.time.LocalDate end = to != null ? to : java.time.LocalDate.now();
        java.time.LocalDate start = from != null ? from : end.minusDays(30);
        return ResponseEntity.ok(ApiResponse.success(service.outOfHours(TenantContext.getTenantIdAsObject(), start, end)));
    }
}
