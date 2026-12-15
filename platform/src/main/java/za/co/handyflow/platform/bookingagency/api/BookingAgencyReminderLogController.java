package za.co.handyflow.platform.bookingagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyReminderLogService;
import za.co.handyflow.platform.bookingagency.dto.ReminderLogResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

/** The reminder log: read-only. */
@RestController
@RequestMapping("/api/v1/booking-agency/reminders")
@RequiredArgsConstructor
@Tag(name = "Booking Agency - Reminder log")
public class BookingAgencyReminderLogController {

    private final BookingAgencyReminderLogService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Reminders sent in the last few days, and what the next two days hold with the reason when a booking gets none")
    public ResponseEntity<ApiResponse<ReminderLogResponse>> log(@RequestParam(required = false) Integer days) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", service.log(TenantContext.getTenantIdAsObject(), days)));
    }
}
