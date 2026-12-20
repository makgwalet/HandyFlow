package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.property.application.internal.PropertyCommsService;
import za.co.handyflow.platform.property.dto.CommsDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Emails, reminders and alerts (PR-5). Sending needs PROPERTY_MANAGE; settings and the manual runs need PROPERTY_ADMIN. */
@RestController
@RequestMapping("/api/v1/property")
@RequiredArgsConstructor
@Tag(name = "Property communications", description = "Send notices and statements, arrears reminders, weekly digest")
public class PropertyCommsController {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final PropertyCommsService comms;
    private final FeatureGuard featureGuard;

    private TenantId tenant() { return TenantContext.getTenantIdAsObject(); }

    @GetMapping("/comms/settings")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    public ResponseEntity<ApiResponse<CommsSettings>> settings() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(comms.settings(tenant())));
    }

    @PutMapping("/comms/settings")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    @Operation(summary = "Turn arrears reminders and the weekly digest on or off; set the reminder days and the addresses")
    public ResponseEntity<ApiResponse<CommsSettings>> save(@Valid @RequestBody CommsSettingsRequest r) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Saved", comms.save(tenant(), r)));
    }

    @GetMapping("/leases/{id}/messages")
    @PreAuthorize("hasAuthority('PROPERTY_READ')")
    @Operation(summary = "Every email sent about this lease and whether it was delivered to the mail server")
    public ResponseEntity<ApiResponse<List<MessageRow>>> messages(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(comms.messages(tenant(), id)));
    }

    @PostMapping("/leases/{id}/notices/{noticeId}/send")
    @PreAuthorize("hasAuthority('PROPERTY_LEASE')")
    @Operation(summary = "Email a recorded notice to the tenant as a PDF")
    public ResponseEntity<ApiResponse<MessageRow>> sendNotice(@PathVariable UUID id, @PathVariable UUID noticeId) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Notice sent", comms.sendNotice(tenant(), id, noticeId)));
    }

    @PostMapping("/leases/{id}/statement/send")
    @PreAuthorize("hasAuthority('PROPERTY_FINANCE')")
    public ResponseEntity<ApiResponse<MessageRow>> sendStatement(@PathVariable UUID id) {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success("Statement sent", comms.sendStatement(tenant(), id)));
    }

    @PostMapping("/comms/reminders/run")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    @Operation(summary = "Send the arrears reminders that are due now (the nightly job does the same)")
    public ResponseEntity<ApiResponse<RunResult>> runReminders() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(comms.runReminders(tenant(), LocalDate.now(SA))));
    }

    @PostMapping("/comms/digest/send")
    @PreAuthorize("hasAuthority('PROPERTY_ADMIN')")
    @Operation(summary = "Send the weekly digest to staff now")
    public ResponseEntity<ApiResponse<RunResult>> digest() {
        featureGuard.requireModule("property");
        return ResponseEntity.ok(ApiResponse.success(comms.digest(tenant(), LocalDate.now(SA), true)));
    }
}
