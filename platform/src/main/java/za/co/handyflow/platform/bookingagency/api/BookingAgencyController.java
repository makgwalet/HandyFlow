package za.co.handyflow.platform.bookingagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyService;
import za.co.handyflow.platform.bookingagency.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/**
 * Foundation-layer endpoints only — agency profile and client
 * portfolio. FeatureGuard-gated the same as every other separately-
 * subscribable module in this platform.
 */
@RestController
@RequestMapping("/api/v1/booking-agency")
@RequiredArgsConstructor
@Tag(name = "Booking Agency", description = "Multi-client booking/scheduling agency practice management")
public class BookingAgencyController {

    private final BookingAgencyService agencyService;
    private final za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyScheduleService scheduleService;
    private final FeatureGuard featureGuard;
    private final za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyMessageService messageService;
    private final za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyRulebookService rulebookService;
    private final za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyInteractionService interactionService;
    private final za.co.handyflow.platform.bookingagency.application.internal.AgencyDocumentService documentService;

    // ── Agency profile ───────────────────────────────────────────────────────

    @GetMapping("/profile")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Get the agency's own practice profile")
    public ResponseEntity<ApiResponse<BookAgencyProfileResponse>> getProfile() {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getProfile(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/profile")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Create or update the agency's practice profile")
    public ResponseEntity<ApiResponse<BookAgencyProfileResponse>> upsertProfile(
            @Valid @RequestBody UpdateBookAgencyProfileRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Profile saved",
                agencyService.upsertProfile(TenantContext.getTenantIdAsObject(), req)));
    }

    // ── Client portfolio ──────────────────────────────────────────────────────

    @GetMapping("/clients")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "List active agency clients")
    public ResponseEntity<ApiResponse<Page<BookAgencyClientResponse>>> getClients(
            @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getClients(TenantContext.getTenantIdAsObject(), pageable)));
    }

    @GetMapping("/clients/lookup")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Find the client a call is for, by the number dialled or a name")
    public ResponseEntity<ApiResponse<java.util.List<ClientLookupResponse>>> lookupClients(@RequestParam String q) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", agencyService.lookupClients(TenantContext.getTenantIdAsObject(), q)));
    }

    @GetMapping("/clients/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyClientResponse>> getClient(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Onboard a new agency client")
    public ResponseEntity<ApiResponse<BookAgencyClientResponse>> createClient(
            @Valid @RequestBody CreateBookAgencyClientRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Client onboarded",
                agencyService.createClient(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/clients/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyClientResponse>> updateClient(
            @PathVariable UUID id, @Valid @RequestBody CreateBookAgencyClientRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Client updated",
                agencyService.updateClient(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/clients/{id}/deactivate")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyClientResponse>> deactivateClient(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Client deactivated",
                agencyService.deactivateClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{id}/reactivate")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyClientResponse>> reactivateClient(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Client reactivated",
                agencyService.reactivateClient(TenantContext.getTenantIdAsObject(), id)));
    }

    @DeleteMapping("/clients/{id}")
    @PreAuthorize("hasAuthority('BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteClient(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        agencyService.deleteClient(TenantContext.getTenantIdAsObject(), id);
        return ResponseEntity.ok(ApiResponse.success("Client deleted", null));
    }

    @PostMapping("/clients/{id}/portal-invites")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Booking Agency Client Portal")
    public ResponseEntity<ApiResponse<PortalAccessGrantResponse>> invitePortalUser(
            @PathVariable UUID id, @Valid @RequestBody InvitePortalUserRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invite sent",
                agencyService.invitePortalUser(TenantContext.getTenantIdAsObject(), id,
                        req.email(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/clients/{id}/portal-invites")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Booking Agency Client Portal")
    public ResponseEntity<ApiResponse<List<PortalAccessGrantResponse>>> getPortalAccessGrants(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getPortalAccessGrants(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{clientId}/portal-invites/{grantId}/resend")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Booking Agency Client Portal")
    public ResponseEntity<ApiResponse<PortalAccessGrantResponse>> resendPortalInvite(
            @PathVariable UUID clientId, @PathVariable UUID grantId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Invite sent again",
                agencyService.resendPortalInvite(TenantContext.getTenantIdAsObject(), clientId, grantId)));
    }

    @PostMapping("/clients/{clientId}/portal-invites/{grantId}/revoke")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @io.swagger.v3.oas.annotations.tags.Tag(name = "Booking Agency Client Portal")
    public ResponseEntity<ApiResponse<PortalAccessGrantResponse>> revokePortalAccess(
            @PathVariable UUID clientId, @PathVariable UUID grantId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Portal access revoked",
                agencyService.revokePortalAccess(TenantContext.getTenantIdAsObject(), clientId, grantId,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/resources")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ResourceResponse>> createResource(
            @Valid @RequestBody CreateResourceRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Resource added",
                agencyService.createResource(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/clients/{clientId}/resources")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<ResourceResponse>>> getResourcesForClient(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getResourcesForClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/resources/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ResourceResponse>> updateResource(
            @PathVariable UUID id, @Valid @RequestBody CreateResourceRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Resource updated",
                agencyService.updateResource(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/resources/{id}/deactivate")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ResourceResponse>> deactivateResource(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Resource deactivated",
                agencyService.deactivateResource(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/resources/{id}/reactivate")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<ResourceResponse>> reactivateResource(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Resource reactivated",
                agencyService.reactivateResource(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Offerings ─────────────────────────────────────────────────────────

    @PostMapping("/offerings")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<OfferingResponse>> createOffering(
            @Valid @RequestBody CreateOfferingRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Offering added",
                agencyService.createOffering(TenantContext.getTenantIdAsObject(), req)));
    }

    @GetMapping("/clients/{clientId}/offerings")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<List<OfferingResponse>>> getOfferingsForClient(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getOfferingsForClient(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/offerings/{id}")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<OfferingResponse>> updateOffering(
            @PathVariable UUID id, @Valid @RequestBody CreateOfferingRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Offering updated",
                agencyService.updateOffering(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/offerings/{id}/deactivate")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<OfferingResponse>> deactivateOffering(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Offering deactivated",
                agencyService.deactivateOffering(TenantContext.getTenantIdAsObject(), id)));
    }

    // ── Bookings ──────────────────────────────────────────────────────────

    @PostMapping("/clients/{clientId}/bookings")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Create a booking — checks for overlap on the resource before confirming")
    public ResponseEntity<ApiResponse<BookingResponse>> createBooking(
            @PathVariable UUID clientId, @Valid @RequestBody CreateBookingRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Booking created",
                agencyService.createBooking(TenantContext.getTenantIdAsObject(), clientId, req, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/clients/{clientId}/bookings")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Page<BookingResponse>>> getBookingsForClient(
            @PathVariable UUID clientId, @PageableDefault(size = 50) Pageable pageable) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getBookingsForClient(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @GetMapping("/clients/{clientId}/diary")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "A client's bookings for a run of days (at most 31), earliest first")
    public ResponseEntity<ApiResponse<java.util.List<BookingResponse>>> diary(
            @PathVariable UUID clientId,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(agencyService.getDiary(TenantContext.getTenantIdAsObject(), clientId, from, to)));
    }

    @GetMapping("/day")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "One day's bookings across all clients (default: today), earliest first")
    public ResponseEntity<ApiResponse<java.util.List<TodayBookingResponse>>> day(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date) {
        featureGuard.requireModule("bookingagency");
        java.time.LocalDate d = date != null ? date : java.time.LocalDate.now(java.time.ZoneId.of("Africa/Johannesburg"));
        return ResponseEntity.ok(ApiResponse.success(agencyService.getDay(TenantContext.getTenantIdAsObject(), d)));
    }

    @PostMapping("/bookings/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookingResponse>> cancelBooking(
            @PathVariable UUID id, @Valid @RequestBody(required = false) ScheduleDtos.CancelBookingRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Booking cancelled",
                agencyService.cancelBooking(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.reason(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/bookings/{id}/confirm")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Confirm a waiting booking on the client's behalf")
    public ResponseEntity<ApiResponse<BookingResponse>> confirmBooking(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Booking confirmed",
                agencyService.confirmBookingForClient(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/bookings/{id}/dismiss-request")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Leave the booking as it is and clear the client's request to change it")
    public ResponseEntity<ApiResponse<BookingResponse>> dismissChangeRequest(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Request cleared", agencyService.dismissChangeRequest(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/bookings/{id}/reschedule")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Move a confirmed booking to another time (and optionally another resource of the same client)")
    public ResponseEntity<ApiResponse<BookingResponse>> rescheduleBooking(
            @PathVariable UUID id, @Valid @RequestBody ScheduleDtos.RescheduleBookingRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Booking rescheduled",
                agencyService.rescheduleBooking(TenantContext.getTenantIdAsObject(), id, req.startDatetime(), req.resourceId(), TenantContext.getCurrentUserId())));
    }

    // ── Diary: weekly hours, closures, availability ───────────────────────

    @GetMapping("/resources/{id}/hours")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Weekly opening hours of a resource")
    public ResponseEntity<ApiResponse<ScheduleDtos.WeeklyHoursResponse>> weeklyHours(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(scheduleService.getWeeklyHours(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/resources/{id}/hours")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Set the weekly opening hours (and breaks) of a resource; an empty list goes back to the single start/end time")
    public ResponseEntity<ApiResponse<ScheduleDtos.WeeklyHoursResponse>> setWeeklyHours(
            @PathVariable UUID id, @Valid @RequestBody ScheduleDtos.SetWeeklyHoursRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Hours saved", scheduleService.setWeeklyHours(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/clients/{clientId}/closures")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<java.util.List<ScheduleDtos.ClosureResponse>>> closures(
            @PathVariable UUID clientId, @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(scheduleService.closures(TenantContext.getTenantIdAsObject(), clientId, from)));
    }

    @PostMapping("/clients/{clientId}/closures")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Close the whole client, or one resource, for a date range (holiday, leave)")
    public ResponseEntity<ApiResponse<ScheduleDtos.ClosureResponse>> addClosure(
            @PathVariable UUID clientId, @Valid @RequestBody ScheduleDtos.CreateClosureRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Closure added",
                scheduleService.addClosure(TenantContext.getTenantIdAsObject(), clientId, req, TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/clients/{clientId}/closures/{closureId}")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteClosure(@PathVariable UUID clientId, @PathVariable UUID closureId) {
        featureGuard.requireModule("bookingagency");
        scheduleService.deleteClosure(TenantContext.getTenantIdAsObject(), clientId, closureId);
        return ResponseEntity.ok(ApiResponse.success("Closure removed", null));
    }

    @GetMapping("/clients/{clientId}/availability")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Free start times on a date for a service, for every active resource of the client (or one)")
    public ResponseEntity<ApiResponse<ScheduleDtos.AvailabilityResponse>> availability(
            @PathVariable UUID clientId, @RequestParam UUID offeringId,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate date,
            @RequestParam(required = false) UUID resourceId,
            @RequestParam(required = false) UUID ignoreBookingId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(scheduleService.availability(TenantContext.getTenantIdAsObject(), clientId, offeringId, date, resourceId, ignoreBookingId)));
    }

    @PostMapping("/bookings/{id}/complete")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookingResponse>> completeBooking(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Booking marked complete",
                agencyService.completeBooking(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/bookings/{id}/no-show")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookingResponse>> markNoShow(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Booking marked no-show",
                agencyService.markNoShow(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{clientId}/invoices")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Generate a retainer invoice for one billing period")
    public ResponseEntity<ApiResponse<BookAgencyInvoiceResponse>> generateInvoice(
            @PathVariable UUID clientId, @Valid @RequestBody GenerateRetainerInvoiceRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Invoice generated",
                agencyService.generateInvoice(TenantContext.getTenantIdAsObject(), clientId, req)));
    }

    @GetMapping("/clients/{clientId}/invoice-preview")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Preview the lines of an invoice for a period, without making it")
    public ResponseEntity<ApiResponse<InvoicePreviewResponse>> previewInvoice(
            @PathVariable UUID clientId,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate periodStart,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate periodEnd) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Invoice preview",
                agencyService.previewInvoice(TenantContext.getTenantIdAsObject(), clientId, periodStart, periodEnd)));
    }

    @GetMapping("/invoices/{id}/lines")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "The lines of an invoice")
    public ResponseEntity<ApiResponse<java.util.List<InvoiceLineResponse>>> invoiceLines(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Invoice lines",
                agencyService.getInvoiceLines(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping("/clients/{clientId}/invoices")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Page<BookAgencyInvoiceResponse>>> getInvoices(
            @PathVariable UUID clientId, @PageableDefault(size = 24) Pageable pageable) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getInvoices(TenantContext.getTenantIdAsObject(), clientId, pageable)));
    }

    @PostMapping("/invoices/{id}/send")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyInvoiceResponse>> sendInvoice(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Invoice sent",
                agencyService.sendInvoice(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/void")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Void an invoice that has received no money")
    public ResponseEntity<ApiResponse<BookAgencyInvoiceResponse>> voidInvoice(
            @PathVariable UUID id, @Valid @RequestBody(required = false) VoidInvoiceRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Invoice voided",
                agencyService.voidInvoice(TenantContext.getTenantIdAsObject(), id, req == null ? null : req.reason())));
    }

    @PostMapping("/invoices/{id}/credit-notes")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Credit part or all of what an invoice still owes")
    public ResponseEntity<ApiResponse<CreditNoteResponse>> createCreditNote(@PathVariable UUID id, @Valid @RequestBody CreateCreditNoteRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Credit note created",
                agencyService.createCreditNote(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/invoices/{id}/credit-notes")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "The credit notes on an invoice")
    public ResponseEntity<ApiResponse<java.util.List<CreditNoteResponse>>> creditNotes(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Credit notes", agencyService.getCreditNotes(TenantContext.getTenantIdAsObject(), id)));
    }

    @GetMapping(value = "/credit-notes/{id}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "A credit note as a PDF")
    public ResponseEntity<byte[]> creditNotePdf(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return pdfResponse(documentService.creditNotePdf(TenantContext.getTenantIdAsObject(), id), "Credit note.pdf");
    }

    @GetMapping("/clients/{clientId}/statement")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "What this client owes, with ageing")
    public ResponseEntity<ApiResponse<ClientStatementResponse>> getStatement(
            @PathVariable UUID clientId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate asOf) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success(
                agencyService.getStatement(TenantContext.getTenantIdAsObject(), clientId, asOf)));
    }

    @GetMapping(value = "/invoices/{id}/pdf", produces = "application/pdf")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "The invoice as a PDF")
    public ResponseEntity<byte[]> invoicePdf(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        byte[] pdf = documentService.invoicePdf(TenantContext.getTenantIdAsObject(), id);
        return pdfResponse(pdf, "Invoice.pdf");
    }

    @PostMapping("/credit-notes/{id}/email")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Email a credit note to the client's contact")
    public ResponseEntity<ApiResponse<String>> emailCreditNote(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Credit note sent", agencyService.emailCreditNote(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{clientId}/statement/email")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "Email the client's statement to the client's contact")
    public ResponseEntity<ApiResponse<String>> emailStatement(@PathVariable UUID clientId) {
        featureGuard.requireModule("bookingagency");
        String to = agencyService.emailStatement(TenantContext.getTenantIdAsObject(), clientId);
        return ResponseEntity.ok(ApiResponse.success("Statement sent", to));
    }

    @GetMapping(value = "/clients/{clientId}/statement/pdf", produces = "application/pdf")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    @Operation(summary = "The client's statement as a PDF")
    public ResponseEntity<byte[]> statementPdf(
            @PathVariable UUID clientId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate asOf) {
        featureGuard.requireModule("bookingagency");
        byte[] pdf = documentService.statementPdf(TenantContext.getTenantIdAsObject(), clientId, asOf);
        return pdfResponse(pdf, "Statement.pdf");
    }

    private static ResponseEntity<byte[]> pdfResponse(byte[] pdf, String fileName) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + fileName + "\"")
                .header("Content-Type", "application/pdf")
                .header("Cache-Control", "no-store")
                .body(pdf);
    }

    @PostMapping("/invoices/{id}/apply-credit")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyInvoiceResponse>> applyCredit(
            @PathVariable UUID id, @Valid @RequestBody ApplyCreditRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Credit used",
                agencyService.applyCredit(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @GetMapping("/clients/{id}/credit")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookingAgencyService.CreditOnAccountResponse>> creditOnAccount(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", agencyService.creditOnAccount(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/invoices/{id}/payments")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BILLING','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<BookAgencyInvoiceResponse>> recordPayment(
            @PathVariable UUID id, @Valid @RequestBody RecordBookAgencyPaymentRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Payment recorded",
                agencyService.recordPayment(TenantContext.getTenantIdAsObject(), id, req,
                        TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    // ---- Client rulebook ----

    @GetMapping("/clients/{id}/rulebook")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RulebookOverviewResponse>> rulebook(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", rulebookService.overview(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/clients/{id}/rulebook")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RulebookResponse>> saveRulebook(@PathVariable UUID id, @RequestBody SaveRulebookRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Draft saved", rulebookService.save(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/clients/{id}/rulebook/send")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RulebookResponse>> sendRulebook(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Sent to the client", rulebookService.send(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/clients/{id}/rulebook/withdraw")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_SETUP','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RulebookResponse>> withdrawRulebook(@PathVariable UUID id) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Taken back", rulebookService.withdraw(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/clients/{id}/rulebook/agree")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<RulebookResponse>> agreeRulebook(@PathVariable UUID id, @RequestBody RulebookNoteRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Recorded as agreed", rulebookService.agree(TenantContext.getTenantIdAsObject(), id, req.note(), TenantContext.getCurrentUserName())));
    }

    // ---- Messages taken for a client ----

    @GetMapping("/clients/{id}/messages")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<java.util.List<AgencyMessageResponse>>> messages(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean openOnly) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", messageService.list(TenantContext.getTenantIdAsObject(), id, openOnly)));
    }

    @PostMapping("/clients/{id}/messages")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgencyMessageResponse>> takeMessage(@PathVariable UUID id, @RequestBody TakeMessageRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Message saved",
                messageService.take(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }

    @PostMapping("/clients/{id}/messages/{messageId}/close")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgencyMessageResponse>> closeMessage(@PathVariable UUID id, @PathVariable UUID messageId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Message closed",
                messageService.close(TenantContext.getTenantIdAsObject(), id, messageId, TenantContext.getCurrentUserName())));
    }

    @PostMapping("/clients/{id}/messages/{messageId}/resend")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<AgencyMessageResponse>> resendMessage(@PathVariable UUID id, @PathVariable UUID messageId) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Message emailed",
                messageService.resend(TenantContext.getTenantIdAsObject(), id, messageId)));
    }

    // ---- Interaction log ----

    @GetMapping("/clients/{id}/interactions")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<java.util.List<InteractionResponse>>> interactions(@PathVariable UUID id, @RequestParam(required = false) String month) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", interactionService.list(TenantContext.getTenantIdAsObject(), id, month)));
    }

    @GetMapping("/clients/{id}/interactions/summary")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_READ','BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<InteractionSummaryResponse>> interactionSummary(@PathVariable UUID id, @RequestParam(required = false) String month) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Success", interactionService.summary(TenantContext.getTenantIdAsObject(), id, month)));
    }

    @PostMapping("/clients/{id}/interactions")
    @PreAuthorize("hasAnyAuthority('BOOKINGAGENCY_MANAGE','BOOKINGAGENCY_BOOK','BOOKINGAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<InteractionResponse>> logInteraction(@PathVariable UUID id, @RequestBody LogInteractionRequest req) {
        featureGuard.requireModule("bookingagency");
        return ResponseEntity.ok(ApiResponse.success("Logged",
                interactionService.log(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId(), TenantContext.getCurrentUserName())));
    }
}