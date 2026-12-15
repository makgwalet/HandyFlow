package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.application.internal.BookingPrivacyService;
import za.co.handyflow.platform.bookings.dto.PrivacyDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/** POPIA tools for Bookings. Administrators only: they show or remove a person's personal details. Every use is logged. */
@RestController
@RequestMapping("/api/v1/bookings/privacy")
@RequiredArgsConstructor
@Tag(name = "Bookings - Privacy (POPIA)")
@PreAuthorize("hasAuthority('BOOKINGS_ADMIN')")
public class BookingPrivacyController {

    private final BookingPrivacyService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/export")
    @Operation(summary = "Everything held about one customer in Bookings, found by email and/or phone. POST so the details are not in the address")
    public ResponseEntity<ApiResponse<ExportResponse>> export(@Valid @RequestBody Lookup who) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.export(TenantContext.getTenantIdAsObject(), who)));
    }

    @PostMapping("/remove")
    @Operation(summary = "Remove one customer's personal details from finished appointments. Bookings still waiting or under way are left and counted")
    public ResponseEntity<ApiResponse<RemoveResponse>> remove(@Valid @RequestBody Lookup who) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.remove(TenantContext.getTenantIdAsObject(), who)));
    }

    @GetMapping("/retention")
    @Operation(summary = "How many months customer details are kept after the appointment (empty: until removed)")
    public ResponseEntity<ApiResponse<RetentionResponse>> retention() {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.retention(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/retention")
    @Operation(summary = "Set or clear the retention period (6 to 120 months). Applied nightly to finished appointments")
    public ResponseEntity<ApiResponse<RetentionResponse>> setRetention(@Valid @RequestBody RetentionRequest request) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.setRetention(TenantContext.getTenantIdAsObject(), request.months())));
    }

    @GetMapping("/log")
    @Operation(summary = "Who exported or removed customer details, and when (latest 100)")
    public ResponseEntity<ApiResponse<List<LogEntry>>> log() {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.log(TenantContext.getTenantIdAsObject())));
    }
}
