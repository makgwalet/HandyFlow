package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.ReminderSettingsService;
import za.co.handyflow.platform.invoicing.application.internal.ReminderSettingsService.View;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/invoicing")
@RequiredArgsConstructor
public class ReminderSettingsController {

    private final ReminderSettingsService service;

    public record SettingsBody(@NotNull Boolean enabled, @NotNull List<Integer> ladder, @NotNull Integer sendHour, @NotNull Boolean weekdaysOnly) {}
    public record OptOutBody(@NotNull Boolean optedOut) {}
    public record OptOutView(boolean optedOut) {}

    @GetMapping("/reminder-settings")
    @PreAuthorize("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')")
    @Operation(summary = "When overdue invoices are chased: on or off, the days overdue, the hour and weekdays-only")
    public ResponseEntity<ApiResponse<View>> get() {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/reminder-settings")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Change the overdue reminder settings")
    public ResponseEntity<ApiResponse<View>> save(@RequestBody @jakarta.validation.Valid SettingsBody b) {
        return ResponseEntity.ok(ApiResponse.success("Reminder settings saved", service.save(TenantContext.getTenantIdAsObject(), b.enabled(), b.ladder(),
                b.sendHour(), b.weekdaysOnly(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/customers/{customerId}/reminders")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Whether this customer is sent overdue reminders")
    public ResponseEntity<ApiResponse<OptOutView>> optOut(@PathVariable UUID customerId) {
        return ResponseEntity.ok(ApiResponse.success(new OptOutView(service.optedOut(TenantContext.getTenantIdAsObject(), customerId))));
    }

    @PutMapping("/customers/{customerId}/reminders")
    @PreAuthorize("hasAuthority('INVOICE_SEND')")
    @Operation(summary = "Stop (or resume) overdue reminder emails to this customer. Staff are still alerted when its invoices go overdue")
    public ResponseEntity<ApiResponse<OptOutView>> setOptOut(@PathVariable UUID customerId, @RequestBody @jakarta.validation.Valid OptOutBody b) {
        service.setOptedOut(TenantContext.getTenantIdAsObject(), customerId, b.optedOut(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(new OptOutView(b.optedOut())));
    }
}
