package za.co.handyflow.platform.bookingagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencySelfService;
import za.co.handyflow.platform.bookingagency.dto.SelfServiceDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.time.LocalDate;
import java.util.List;

/**
 * A customer's own booking, from the private link in their booking email. No login and no TenantContext: the key in the link names the
 * booking. The path sits under /api/v1/public/booking-manage/, which SecurityConfig already permits (Bookings uses the same prefix; the extra "agency" segment keeps the two apart). The service limits per key; RateLimitFilter has no per-IP rule for these paths unless one is added.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Booking Agency - Customer self-service (public)", description = "A customer moves or cancels their own booking from the link in their email")
public class PublicAgencyBookingController {

    private final BookingAgencySelfService service;

    @GetMapping("/api/v1/public/booking-manage/agency/{token}")
    @Operation(summary = "A customer's own booking, from the private link in their email")
    public ResponseEntity<ApiResponse<ManageResponse>> manage(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(service.manage(token)));
    }

    @PostMapping("/api/v1/public/booking-manage/agency/{token}/cancel")
    @Operation(summary = "The customer cancels their own booking, up to the cut-off")
    public ResponseEntity<ApiResponse<ManageResponse>> cancel(@PathVariable String token, @Valid @RequestBody(required = false) CancelRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.cancel(token, request == null ? null : request.reason())));
    }

    @GetMapping("/api/v1/public/booking-manage/agency/{token}/slots")
    @Operation(summary = "Free times for the customer's own booking (same service and person) on one day")
    public ResponseEntity<ApiResponse<List<Slot>>> slots(@PathVariable String token,
                                                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(ApiResponse.success(service.slots(token, date)));
    }

    @PostMapping("/api/v1/public/booking-manage/agency/{token}/move")
    @Operation(summary = "The customer moves their own booking to another free time, up to the cut-off")
    public ResponseEntity<ApiResponse<ManageResponse>> move(@PathVariable String token, @Valid @RequestBody MoveRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.move(token, request.date(), request.startTime())));
    }
}
