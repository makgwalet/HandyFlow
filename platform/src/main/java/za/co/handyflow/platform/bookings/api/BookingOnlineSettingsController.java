package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.application.internal.BookingOnlineService;
import za.co.handyflow.platform.bookings.dto.OnlineBookingDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** The owner's online booking settings: on or off, approval, cancel cut-off, intro and policy text. */
@RestController
@RequestMapping("/api/v1/bookings/online-settings")
@RequiredArgsConstructor
@Tag(name = "Bookings - Online booking settings")
public class BookingOnlineSettingsController {

    private final BookingOnlineService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "Online booking settings and the public page address")
    public ResponseEntity<ApiResponse<SettingsResponse>> get() {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('BOOKINGS_ADMIN')")
    @Operation(summary = "Change online booking settings (turn the public page on or off)")
    public ResponseEntity<ApiResponse<SettingsResponse>> save(@Valid @RequestBody SettingsRequest request) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success(service.saveSettings(TenantContext.getTenantIdAsObject(), request)));
    }
}
