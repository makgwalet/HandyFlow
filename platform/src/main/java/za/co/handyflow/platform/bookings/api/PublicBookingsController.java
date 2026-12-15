package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.bookings.application.internal.BookingOnlineService;
import za.co.handyflow.platform.bookings.dto.OnlineBookingDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The public booking page's API. No login and no TenantContext: the page address (slug) names the business and a customer's private link key
 * names their booking. Both paths are permitted in SecurityConfig and rate limited per IP in RateLimitFilter; the service adds per-email and
 * per-business limits.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Bookings - Online booking (public)", description = "A business's public booking page")
public class PublicBookingsController {

    private final BookingOnlineService service;

    @GetMapping("/api/v1/public/online-booking/{slug}")
    @Operation(summary = "The business, its services and its people, for the public booking page. 404 when the page is off")
    public ResponseEntity<ApiResponse<PublicBusiness>> business(@PathVariable String slug) {
        return ResponseEntity.ok(ApiResponse.success(service.business(slug)));
    }

    @GetMapping("/api/v1/public/online-booking/{slug}/slots")
    @Operation(summary = "Free start times for one service on one day, optionally for one person")
    public ResponseEntity<ApiResponse<List<PublicSlot>>> slots(@PathVariable String slug, @RequestParam UUID serviceId,
                                                              @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                                              @RequestParam(required = false) UUID staffId) {
        return ResponseEntity.ok(ApiResponse.success(service.slots(slug, serviceId, date, staffId)));
    }

    @PostMapping("/api/v1/public/online-booking/{slug}/book")
    @Operation(summary = "Book. The answer carries the key to the customer's private manage link")
    public ResponseEntity<ApiResponse<PublicBookResponse>> book(@PathVariable String slug, @Valid @RequestBody PublicBookRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(service.book(slug, request)));
    }

    @GetMapping("/api/v1/public/booking-manage/{token}")
    @Operation(summary = "A customer's own booking, from the private link in their email")
    public ResponseEntity<ApiResponse<ManageResponse>> manage(@PathVariable String token) {
        return ResponseEntity.ok(ApiResponse.success(service.manage(token)));
    }

    @PostMapping("/api/v1/public/booking-manage/{token}/cancel")
    @Operation(summary = "The customer cancels their own booking, up to the business's cut-off")
    public ResponseEntity<ApiResponse<ManageResponse>> cancel(@PathVariable String token, @Valid @RequestBody(required = false) ManageCancelRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.cancel(token, request == null ? null : request.reason())));
    }

    @GetMapping("/api/v1/public/booking-manage/{token}/slots")
    @Operation(summary = "Free times for the customer's own booking (same service and person) on one day")
    public ResponseEntity<ApiResponse<List<PublicSlot>>> manageSlots(@PathVariable String token,
                                                                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(ApiResponse.success(service.manageSlots(token, date)));
    }

    @PostMapping("/api/v1/public/booking-manage/{token}/move")
    @Operation(summary = "The customer moves their own booking to another free time, up to the business's cut-off")
    public ResponseEntity<ApiResponse<ManageResponse>> move(@PathVariable String token, @Valid @RequestBody ManageMoveRequest request) {
        return ResponseEntity.ok(ApiResponse.success(service.move(token, request.date(), request.startTime())));
    }
}
