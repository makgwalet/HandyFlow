package za.co.handyflow.platform.debtcollection.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules.Settings;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionService;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionService.Event;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionService.Watch;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Watch for debts that may be time-barred. The period is a setting for counsel to confirm; nothing here is a legal statement. */
@RestController
@RequestMapping("/api/v1/debtcollection")
@RequiredArgsConstructor
@Tag(name = "Debt Collection - Prescription watch")
public class PrescriptionController {

    public record EventBody(LocalDate eventDate, String note) {}

    private final PrescriptionService service;
    private final FeatureGuard featureGuard;

    @GetMapping("/prescription/settings")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<Settings>> settings() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/prescription/settings")
    @PreAuthorize("hasAuthority('DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Set the prescription watch (years, warning days, whether part payments restart the clock, legal source). Off by default; counsel should confirm the values")
    public ResponseEntity<ApiResponse<Settings>> save(@RequestBody Settings body) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success("Prescription settings saved", service.save(TenantContext.getTenantIdAsObject(), body)));
    }

    @GetMapping("/prescription/watch")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Open cases whose debt may be time-barred or is close to it, soonest first, plus how many cases have no date to count from. Empty while the watch is off")
    public ResponseEntity<ApiResponse<Watch>> watch() {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.watch(TenantContext.getTenantIdAsObject(), LocalDate.now())));
    }

    @PostMapping("/cases/{id}/prescription-events")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    @Operation(summary = "Record something that restarts the clock on this debt, for example the debtor acknowledged it in writing. A note is required")
    public ResponseEntity<ApiResponse<Event>> recordEvent(@PathVariable UUID id, @RequestBody EventBody body) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Recorded",
                service.recordEvent(TenantContext.getTenantIdAsObject(), id, body.eventDate(), body.note(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/cases/{id}/prescription-events")
    @PreAuthorize("hasAnyAuthority('DEBTCOLLECTION_READ','DEBTCOLLECTION_MANAGE','DEBTCOLLECTION_ADMIN')")
    public ResponseEntity<ApiResponse<List<Event>>> events(@PathVariable UUID id) {
        featureGuard.requireModule("debtcollection");
        return ResponseEntity.ok(ApiResponse.success(service.events(TenantContext.getTenantIdAsObject(), id)));
    }
}
