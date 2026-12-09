package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkSettingsService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

@RestController
@RequestMapping("/api/v1/bookkeeping/settings")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - settings", description = "Per-business switches, off until an administrator turns them on")
public class BkSettingsController {

    public record UpdateRequest(String journalSeparation, Integer closeDueDay, String clientReminders, Integer reminderAfterDays, String reconciliationReview) {}

    private final BkSettingsService settings;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_READ','BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkSettingsService.Settings>> get() {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(settings.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('BOOKKEEPING_ADMIN')")
    public ResponseEntity<ApiResponse<BkSettingsService.Settings>> update(@RequestBody UpdateRequest request) {
        featureGuard.requireModule("bookkeeping");
        var tenant = TenantContext.getTenantIdAsObject();
        var by = TenantContext.getCurrentUserId();
        if (request.journalSeparation() != null) settings.setJournalSeparation(tenant, request.journalSeparation(), by);
        if (request.closeDueDay() != null) settings.setCloseDueDay(tenant, request.closeDueDay(), by);
        if (request.reconciliationReview() != null) settings.setReconciliationReview(tenant, request.reconciliationReview(), by);
        if (request.clientReminders() != null || request.reminderAfterDays() != null) settings.setClientReminders(tenant, request.clientReminders(), request.reminderAfterDays(), by);
        return ResponseEntity.ok(ApiResponse.success("Saved", settings.get(tenant)));
    }
}
