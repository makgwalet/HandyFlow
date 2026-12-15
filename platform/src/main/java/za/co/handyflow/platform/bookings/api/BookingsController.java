package za.co.handyflow.platform.bookings.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.bookings.application.internal.BookingConfirmationPdfService;
import za.co.handyflow.platform.bookings.application.internal.BookingDaySheetService;
import za.co.handyflow.platform.bookings.domain.model.AccessScope;
import za.co.handyflow.platform.bookings.application.internal.BookingsService;
import za.co.handyflow.platform.bookings.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookings")
@RequiredArgsConstructor
@Tag(name = "Bookings", description = "Appointment scheduling, availability and booking management")
public class BookingsController {

    private final BookingsService               bookingsService;
    private final BookingConfirmationPdfService confirmationPdfService;
    private final BookingDaySheetService daySheetService;

    // ── Services ──────────────────────────────────────────────────────────────

    @GetMapping("/services")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "List all active booking services")
    public ResponseEntity<ApiResponse<List<ServiceResponse>>> getServices() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getServices(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/services")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Create a new bookable service")
    public ResponseEntity<ApiResponse<ServiceResponse>> createService(
            @Valid @RequestBody CreateServiceRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Service created",
                bookingsService.createService(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/services/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Update a booking service")
    public ResponseEntity<ApiResponse<ServiceResponse>> updateService(
            @PathVariable UUID id,
            @Valid @RequestBody CreateServiceRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Service updated",
                bookingsService.updateService(TenantContext.getTenantIdAsObject(), id, req)));
    }

    public record OnlineSwitchRequest(boolean bookableOnline) {}

    @PutMapping("/services/{id}/online")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Show or hide a service on the public booking page")
    public ResponseEntity<ApiResponse<ServiceResponse>> setServiceOnline(
            @PathVariable UUID id,
            @RequestBody OnlineSwitchRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Service updated",
                bookingsService.setServiceOnline(TenantContext.getTenantIdAsObject(), id, req.bookableOnline())));
    }

    // ── Staff ─────────────────────────────────────────────────────────────────

    @GetMapping("/staff")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "List all active booking staff")
    public ResponseEntity<ApiResponse<List<StaffResponse>>> getStaff() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getStaff(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/staff")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Add a staff member for bookings")
    public ResponseEntity<ApiResponse<StaffResponse>> createStaff(
            @Valid @RequestBody CreateStaffRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Staff added",
                bookingsService.createStaff(TenantContext.getTenantIdAsObject(), req)));
    }

    // ── Availability ──────────────────────────────────────────────────────────

    @PostMapping("/availability")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Set working hours for a staff member or the whole business")
    public ResponseEntity<ApiResponse<Void>> setAvailability(
            @Valid @RequestBody SetAvailabilityRequest req) {
        bookingsService.setAvailability(TenantContext.getTenantIdAsObject(), req);
        return ResponseEntity.ok(ApiResponse.success("Availability set", null));
    }

    @GetMapping("/availability")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "The working hours that are set, for one staff member or (no staffId) the business")
    public ResponseEntity<ApiResponse<List<AvailabilityResponse>>> getAvailability(@RequestParam(required = false) UUID staffId) {
        return ResponseEntity.ok(ApiResponse.success("Success", bookingsService.getAvailability(TenantContext.getTenantIdAsObject(), staffId)));
    }

    @DeleteMapping("/availability/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Remove one row of working hours (a day off)")
    public ResponseEntity<ApiResponse<Void>> deleteAvailability(@PathVariable UUID id) {
        bookingsService.deleteAvailability(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Working hours removed", null));
    }

    @GetMapping("/blocks")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "Blocked days and times between two dates (default: the next 90 days)")
    public ResponseEntity<ApiResponse<List<BlockResponse>>> getBlocks(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success", bookingsService.getBlocks(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @DeleteMapping("/blocks/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Remove a block")
    public ResponseEntity<ApiResponse<Void>> deleteBlock(@PathVariable UUID id) {
        bookingsService.deleteBlock(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Block removed", null));
    }

    @PostMapping("/blocks")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Block time — lunch, holiday, leave")
    public ResponseEntity<ApiResponse<Void>> addBlock(
            @Valid @RequestBody AddBlockRequest req) {
        bookingsService.addBlock(TenantContext.getTenantIdAsObject(), req);
        return ResponseEntity.status(201).body(ApiResponse.success("Block added", null));
    }

    // ── Available slots ───────────────────────────────────────────────────────

    @GetMapping("/available-slots")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "Get available time slots for a service on a date")
    public ResponseEntity<ApiResponse<List<AvailableSlot>>> getAvailableSlots(
            @RequestParam UUID serviceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID staffId) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getAvailableSlots(
                        TenantContext.getTenantIdAsObject(), serviceId, date, staffId)));
    }

    // ── Bookings ──────────────────────────────────────────────────────────────

    @GetMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "List bookings with optional status, date, date range, staff and search filters",
            description = "Use `date` for single-day filtering (BookingsTab). Use `dateFrom`+`dateTo` for week-range filtering (CalendarTab). `date` takes precedence over `dateFrom`/`dateTo` if both are supplied.")
    public ResponseEntity<ApiResponse<Page<BookingResponse>>> getBookings(
            @RequestParam(required = false) String status,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateFrom,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateTo,
            @RequestParam(required = false) UUID staffId,
            @RequestParam(required = false) String search,
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getBookings(TenantContext.getTenantIdAsObject(),
                        status, date, dateFrom, dateTo, ownStaffId() != null ? ownStaffId() : staffId, search, pageable)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "Get booking detail")
    public ResponseEntity<ApiResponse<BookingResponse>> getBooking(@PathVariable UUID id) {
        bookingsService.requireVisible(TenantContext.getTenantIdAsObject(), id, ownStaffId());
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getBooking(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Create a new booking — checks slot availability and lead time automatically")
    public ResponseEntity<ApiResponse<BookingResponse>> createBooking(
            @Valid @RequestBody CreateBookingRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Booking created",
                bookingsService.createBooking(TenantContext.getTenantIdAsObject(), req)));
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Confirm a pending booking")
    public ResponseEntity<ApiResponse<BookingResponse>> confirm(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Booking confirmed",
                bookingsService.confirmBooking(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN','BOOKINGS_OWN')")
    @Operation(summary = "Mark booking as in progress")
    public ResponseEntity<ApiResponse<BookingResponse>> start(@PathVariable UUID id) {
        bookingsService.requireVisible(TenantContext.getTenantIdAsObject(), id, ownStaffId());
        return ResponseEntity.ok(ApiResponse.success("Booking started",
                bookingsService.startBooking(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/complete")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN','BOOKINGS_OWN')")
    @Operation(summary = "Complete a booking")
    public ResponseEntity<ApiResponse<BookingResponse>> complete(@PathVariable UUID id) {
        bookingsService.requireVisible(TenantContext.getTenantIdAsObject(), id, ownStaffId());
        return ResponseEntity.ok(ApiResponse.success("Booking completed",
                bookingsService.completeBooking(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Cancel a booking")
    public ResponseEntity<ApiResponse<BookingResponse>> cancel(
            @PathVariable UUID id,
            @Valid @RequestBody CancelBookingRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Booking cancelled",
                bookingsService.cancelBooking(TenantContext.getTenantIdAsObject(),
                        id, req.reason())));
    }

    @PostMapping("/{id}/no-show")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN','BOOKINGS_OWN')")
    @Operation(summary = "Mark a booking as no-show")
    public ResponseEntity<ApiResponse<BookingResponse>> noShow(@PathVariable UUID id) {
        bookingsService.requireVisible(TenantContext.getTenantIdAsObject(), id, ownStaffId());
        return ResponseEntity.ok(ApiResponse.success("Marked as no-show",
                bookingsService.markNoShow(TenantContext.getTenantIdAsObject(), id)));
    }

    /**
     * Reschedule an existing booking to a new date and time.
     *
     * WHY POST and not PUT?
     * PUT implies replacing the entire resource.  Reschedule is an action
     * (verb) applied to the booking — it changes the slot but preserves
     * the booking number, client, service, and audit history.
     * POST /{id}/reschedule reads as "perform the reschedule action on booking {id}".
     */
    @PutMapping("/{id}/details")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Correct the client's name, contact details and notes on a booking that is not finished")
    public ResponseEntity<ApiResponse<BookingResponse>> updateDetails(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateBookingDetailsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Booking updated",
                bookingsService.updateDetails(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/{id}/reschedule")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_BOOK','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Reschedule a booking to a new date/time — preserves booking number and history")
    public ResponseEntity<ApiResponse<BookingResponse>> reschedule(
            @PathVariable UUID id,
            @Valid @RequestBody RescheduleBookingRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Booking rescheduled",
                bookingsService.rescheduleBooking(
                        TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping(value = "/day-sheet.pdf", produces = "application/pdf")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "Printable day sheet: every live booking on one day, for everyone or one staff member")
    public void downloadDaySheet(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID staffId,
            jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        UUID own = ownStaffId();
        byte[] pdf = daySheetService.pdf(TenantContext.getTenantIdAsObject(), date, own != null ? own : staffId);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"day-sheet-" + date + ".pdf\"");
        response.setHeader("Cache-Control", "no-cache");
        response.getOutputStream().write(pdf);
    }

    @GetMapping(value = "/{id}/confirmation.pdf", produces = "application/pdf")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_READ','BOOKINGS_OWN')")
    @Operation(summary = "Download booking confirmation as PDF",
            description = "Re-downloadable confirmation PDF. Same content as the email attachment.")
    public void downloadConfirmationPdf(
            @PathVariable UUID id,
            jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        var tenantId = TenantContext.getTenantIdAsObject();
        bookingsService.requireVisible(tenantId, id, ownStaffId());
        var booking  = bookingsService.getBookingEntity(tenantId, id);
        var pdf      = confirmationPdfService.generate(tenantId, booking);
        var filename = "booking-confirmation-" + booking.getBookingNumber() + ".pdf";
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + filename + "\"");
        response.setHeader("Cache-Control", "no-cache");
        response.getOutputStream().write(pdf);
    }

    @PutMapping("/staff/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Update a staff member's name, email or phone")
    public ResponseEntity<ApiResponse<StaffResponse>> updateStaff(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateStaffRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Staff updated",
                bookingsService.updateStaff(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @DeleteMapping("/staff/{id}")
    @PreAuthorize("hasAuthority('BOOKINGS_ADMIN')")
    @Operation(summary = "Deactivate a staff member")
    public ResponseEntity<ApiResponse<Void>> deactivateStaff(@PathVariable UUID id) {
        bookingsService.deactivateStaff(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Staff deactivated", null));
    }

    @DeleteMapping("/services/{id}")
    @PreAuthorize("hasAuthority('BOOKINGS_ADMIN')")
    @Operation(summary = "Soft-delete a booking service")
    public ResponseEntity<ApiResponse<Void>> deleteService(@PathVariable UUID id) {
        bookingsService.deleteService(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Service deleted", null));
    }

    @GetMapping("/services/{id}/staff")
    @PreAuthorize("hasAuthority('BOOKINGS_READ')")
    @Operation(summary = "Get staff members assigned to a service")
    public ResponseEntity<ApiResponse<List<UUID>>> getServiceStaff(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                bookingsService.getServiceStaff(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/services/{id}/staff")
    @PreAuthorize("hasAnyAuthority('BOOKINGS_SETUP','BOOKINGS_MANAGE','BOOKINGS_ADMIN')")
    @Operation(summary = "Set which staff members can perform this service")
    public ResponseEntity<ApiResponse<Void>> setServiceStaff(
            @PathVariable UUID id,
            @RequestBody @jakarta.validation.constraints.Size(max = 200) List<UUID> staffIds) {
        bookingsService.setServiceStaff(TenantContext.getTenantIdAsObject(), id, staffIds);
        return ResponseEntity.ok(ApiResponse.success("Staff assignments updated", null));
    }

    /**
     * For someone who holds BOOKINGS_OWN and none of READ/MANAGE/ADMIN: the staff member their login is linked to (403 when not linked).
     * For everyone else: null, meaning the whole diary.
     */
    private UUID ownStaffId() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return null;
        var names = auth.getAuthorities().stream().map(org.springframework.security.core.GrantedAuthority::getAuthority).toList();
        if (AccessScope.of(names) != AccessScope.OWN) return null;
        return bookingsService.staffIdForUser(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId());
    }
}
