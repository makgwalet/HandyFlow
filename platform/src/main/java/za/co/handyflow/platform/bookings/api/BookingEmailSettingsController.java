package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.bookings.application.internal.BookingsService;
import za.co.handyflow.platform.bookings.application.internal.BookingsService.EmailSettings;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** Which optional emails to customers are switched on. Today: the no-show notice (off until the owner turns it on). */
@RestController
@RequestMapping("/api/v1/bookings/email-settings")
@RequiredArgsConstructor
@Tag(name = "Bookings: email settings")
public class BookingEmailSettingsController {

    private final BookingsService bookingsService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Which optional customer emails are on")
    public ResponseEntity<ApiResponse<EmailSettings>> get() {
        return ResponseEntity.ok(ApiResponse.success("Success", bookingsService.emailSettings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Switch optional customer emails on or off")
    public ResponseEntity<ApiResponse<EmailSettings>> save(@RequestBody EmailSettings req) {
        return ResponseEntity.ok(ApiResponse.success("Saved", bookingsService.saveEmailSettings(TenantContext.getTenantIdAsObject(), req)));
    }
}
