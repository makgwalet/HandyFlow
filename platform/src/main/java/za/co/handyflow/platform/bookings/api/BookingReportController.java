package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookings.application.internal.BookingReportService;
import za.co.handyflow.platform.bookings.dto.BookingReportResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;

/** The Bookings report. It shows revenue, so it is for managers and owners only. */
@RestController
@RequestMapping("/api/v1/bookings/report")
@RequiredArgsConstructor
@Tag(name = "Bookings - Report")
public class BookingReportController {

    private final BookingReportService service;
    private final FeatureGuard featureGuard;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "No-shows, cancellations, revenue, busiest times, and results by service, person and source for a range of days")
    public ResponseEntity<ApiResponse<BookingReportResponse>> report(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        featureGuard.requireModule("bookings");
        return ResponseEntity.ok(ApiResponse.success("Success", service.report(TenantContext.getTenantIdAsObject(), from, to)));
    }
}
