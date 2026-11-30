package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.SmsReminderService;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** Whether overdue reminders are also texted, and the recent texts. */
@RestController
@RequestMapping("/api/v1/invoicing/sms-reminders")
@RequiredArgsConstructor
public class SmsReminderController {

    private final SmsReminderService service;

    public record Body(boolean enabled) {}

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Whether SMS reminders are on, and whether an SMS provider is configured")
    public ResponseEntity<ApiResponse<SmsReminderService.View>> view() {
        return ResponseEntity.ok(ApiResponse.success(service.view(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Turn SMS reminders on or off")
    public ResponseEntity<ApiResponse<SmsReminderService.View>> save(@RequestBody Body body) {
        return ResponseEntity.ok(ApiResponse.success(service.save(TenantContext.getTenantIdAsObject(), body.enabled())));
    }

    @GetMapping("/recent")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "The most recent SMS reminders and how each went")
    public ResponseEntity<ApiResponse<List<SmsReminderService.Item>>> recent(@RequestParam(defaultValue = "30") int limit) {
        return ResponseEntity.ok(ApiResponse.success(service.recent(TenantContext.getTenantIdAsObject(), limit)));
    }
}
