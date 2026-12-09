package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionRules.Settings;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionService.Event;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionService.Watch;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Watch for debts that may be time-barred. The period is a setting for counsel to confirm; nothing here is a legal statement. */
@RestController
@RequestMapping("/api/v1/collections-agency")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Prescription watch")
public class CollAgencyPrescriptionController {

    public record EventBody(LocalDate eventDate, String note) {}

    private final CollAgencyPrescriptionService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/prescription/settings")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/prescription/settings")
    @PreAuthorize("hasAuthority('COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Set the prescription watch (years, warning days, whether part payments restart the clock, legal source). Off by default; counsel should confirm the values")
    public ResponseEntity<ApiResponse<Settings>> save(@RequestBody Settings body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success("Prescription settings saved", service.save(TenantContext.getTenantIdAsObject(), body)));
    }

    @GetMapping("/prescription/watch")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Open accounts whose debt may be time-barred or is close to it, soonest first, plus how many accounts have no date to count from. Empty while the watch is off")
    public ResponseEntity<ApiResponse<Watch>> watch() {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.watch(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @PostMapping("/debtor-accounts/{id}/prescription-events")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Record something that restarts the clock on this debt, for example the debtor acknowledged it in writing. A note is required")
    public ResponseEntity<ApiResponse<Event>> recordEvent(@PathVariable UUID id, @RequestBody EventBody body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Recorded",
                service.recordEvent(TenantContext.getTenantIdAsObject(), id, body.eventDate(), body.note(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/debtor-accounts/{id}/prescription-events")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_READ','COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<Event>>> events(@PathVariable UUID id) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.events(TenantContext.getTenantIdAsObject(), id)));
    }
}
