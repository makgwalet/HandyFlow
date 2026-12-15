package za.co.handyflow.platform.bookingagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.bookingagency.application.internal.BookingAgencyPortalDataService;
import za.co.handyflow.platform.bookingagency.dto.*;

import java.util.List;
import java.util.UUID;

import za.co.handyflow.platform.shared.ApiResponse;

@RestController
@RequestMapping("/api/v1/booking-agency/portal")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Booking Agency Client Portal", description = "Client-facing data access")
public class BookingAgencyPortalDataController {

    private final BookingAgencyPortalDataService portalDataService;

    @GetMapping("/clients")
    @Operation(summary = "List every client this portal user has access to")
    public ResponseEntity<ApiResponse<List<PortalClientSummaryResponse>>> getMyClients() {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyClients(getPortalUserId())));
    }

    @GetMapping("/clients/{clientId}/resources")
    public ResponseEntity<ApiResponse<List<ResourceResponse>>> getMyResources(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(
                portalDataService.getMyResources(getPortalUserId(), clientId)));
    }

    @GetMapping("/clients/{clientId}/offerings")
    public ResponseEntity<ApiResponse<List<OfferingResponse>>> getMyOfferings(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(
                portalDataService.getMyOfferings(getPortalUserId(), clientId)));
    }

    @GetMapping("/clients/{clientId}/invoices")
    @Operation(summary = "Invoices sent to this client (drafts are not shown)")
    public ResponseEntity<ApiResponse<List<BookAgencyInvoiceResponse>>> getMyInvoices(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyInvoices(getPortalUserId(), clientId)));
    }

    @GetMapping("/clients/{clientId}/bookings")
    public ResponseEntity<ApiResponse<Page<BookingResponse>>> getMyBookings(
            @PathVariable UUID clientId, @PageableDefault(size = 24) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success(
                portalDataService.getMyBookings(getPortalUserId(), clientId, pageable)));
    }

    @GetMapping("/clients/{clientId}/diary")
    @Operation(summary = "The client's diary for up to 31 days")
    public ResponseEntity<ApiResponse<List<BookingResponse>>> getMyDiary(
            @PathVariable UUID clientId,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyDiary(getPortalUserId(), clientId, from, to)));
    }

    @GetMapping("/clients/{clientId}/interactions/summary")
    @Operation(summary = "What the agency handled for this client in a month")
    public ResponseEntity<ApiResponse<InteractionSummaryResponse>> getInteractionSummary(@PathVariable UUID clientId, @RequestParam(required = false) String month) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyInteractionSummary(getPortalUserId(), clientId, month)));
    }

    @GetMapping("/clients/{clientId}/rulebook")
    @Operation(summary = "How the agency answers for this client: the approved rulebook and any version waiting for approval")
    public ResponseEntity<ApiResponse<RulebookOverviewResponse>> getRulebook(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyRulebook(getPortalUserId(), clientId)));
    }

    @PostMapping("/clients/{clientId}/rulebook/{versionId}/approve")
    @Operation(summary = "Approve the rulebook version that was sent")
    public ResponseEntity<ApiResponse<RulebookResponse>> approveRulebook(@PathVariable UUID clientId, @PathVariable UUID versionId) {
        return ResponseEntity.ok(ApiResponse.success("Approved", portalDataService.approveMyRulebook(getPortalUserId(), clientId, versionId)));
    }

    @PostMapping("/clients/{clientId}/rulebook/{versionId}/changes")
    @Operation(summary = "Send the rulebook version back and say what to change")
    public ResponseEntity<ApiResponse<RulebookResponse>> askRulebookChanges(@PathVariable UUID clientId, @PathVariable UUID versionId, @RequestBody RulebookNoteRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Sent back", portalDataService.askMyRulebookChanges(getPortalUserId(), clientId, versionId, req.note())));
    }

    @GetMapping("/clients/{clientId}/messages")
    @Operation(summary = "Messages the agency took for this client")
    public ResponseEntity<ApiResponse<List<AgencyMessageResponse>>> getMessages(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyMessages(getPortalUserId(), clientId)));
    }

    @GetMapping("/clients/{clientId}/messages/unread-count")
    @Operation(summary = "How many messages are still unread")
    public ResponseEntity<ApiResponse<Integer>> getUnreadMessages(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyUnreadMessages(getPortalUserId(), clientId)));
    }

    @PostMapping("/clients/{clientId}/messages/{messageId}/read")
    @Operation(summary = "Mark a message as read")
    public ResponseEntity<ApiResponse<AgencyMessageResponse>> markMessageRead(@PathVariable UUID clientId, @PathVariable UUID messageId) {
        return ResponseEntity.ok(ApiResponse.success("Marked as read", portalDataService.markMessageRead(getPortalUserId(), clientId, messageId)));
    }

    @GetMapping("/clients/{clientId}/waiting")
    @Operation(summary = "Bookings waiting for the client to approve or decline")
    public ResponseEntity<ApiResponse<List<BookingResponse>>> getWaiting(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyWaiting(getPortalUserId(), clientId)));
    }

    @PostMapping("/clients/{clientId}/bookings/{bookingId}/approve")
    @Operation(summary = "Approve a booking that is waiting for the client")
    public ResponseEntity<ApiResponse<BookingResponse>> approve(@PathVariable UUID clientId, @PathVariable UUID bookingId) {
        return ResponseEntity.ok(ApiResponse.success("Booking approved", portalDataService.approveBooking(getPortalUserId(), clientId, bookingId)));
    }

    @PostMapping("/clients/{clientId}/bookings/{bookingId}/request-change")
    @Operation(summary = "Ask the agency to cancel or move a confirmed booking")
    public ResponseEntity<ApiResponse<BookingResponse>> requestChange(@PathVariable UUID clientId, @PathVariable UUID bookingId,
                                                                      @RequestBody java.util.Map<String, String> body) {
        return ResponseEntity.ok(ApiResponse.success("Your request was sent to your agency",
                portalDataService.requestChange(getPortalUserId(), clientId, bookingId, body.get("type"), body.get("note"))));
    }

    @PostMapping("/clients/{clientId}/bookings/{bookingId}/decline")
    @Operation(summary = "Decline a booking that is waiting for the client")
    public ResponseEntity<ApiResponse<BookingResponse>> decline(@PathVariable UUID clientId, @PathVariable UUID bookingId,
                                                                @RequestBody(required = false) java.util.Map<String, String> body) {
        String reason = body == null ? null : body.get("reason");
        return ResponseEntity.ok(ApiResponse.success("Booking declined", portalDataService.declineBooking(getPortalUserId(), clientId, bookingId, reason)));
    }

    @GetMapping("/clients/{clientId}/activity")
    @Operation(summary = "What was booked for the client in a month (yyyy-MM)")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.bookingagency.domain.model.ActivityRules.Summary>> getMyActivity(
            @PathVariable UUID clientId, @RequestParam String month) {
        java.time.YearMonth ym;
        try { ym = java.time.YearMonth.parse(month); }
        catch (java.time.format.DateTimeParseException e) {
            throw new za.co.handyflow.platform.shared.HandyFlowException("Month must look like 2026-12", org.springframework.http.HttpStatus.BAD_REQUEST, "BAD_MONTH");
        }
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyActivity(getPortalUserId(), clientId, ym)));
    }

    @GetMapping(value = "/invoices/{invoiceId}/pdf", produces = "application/pdf")
    @Operation(summary = "An invoice sent to this client, as a PDF")
    public ResponseEntity<byte[]> invoicePdf(@PathVariable UUID invoiceId) {
        return pdf(portalDataService.getMyInvoicePdf(getPortalUserId(), invoiceId), "Invoice.pdf");
    }

    @GetMapping("/clients/{clientId}/credit-notes")
    @Operation(summary = "Credit notes issued to this client")
    public ResponseEntity<ApiResponse<List<PortalCreditNoteResponse>>> getMyCreditNotes(@PathVariable UUID clientId) {
        return ResponseEntity.ok(ApiResponse.success(portalDataService.getMyCreditNotes(getPortalUserId(), clientId)));
    }

    @GetMapping(value = "/credit-notes/{creditNoteId}/pdf", produces = "application/pdf")
    @Operation(summary = "A credit note issued to this client, as a PDF")
    public ResponseEntity<byte[]> creditNotePdf(@PathVariable UUID creditNoteId) {
        return pdf(portalDataService.getMyCreditNotePdf(getPortalUserId(), creditNoteId), "Credit note.pdf");
    }

    @GetMapping(value = "/clients/{clientId}/statement/pdf", produces = "application/pdf")
    @Operation(summary = "What the client owes today, as a PDF")
    public ResponseEntity<byte[]> statementPdf(@PathVariable UUID clientId) {
        return pdf(portalDataService.getMyStatementPdf(getPortalUserId(), clientId), "Statement.pdf");
    }

    private static ResponseEntity<byte[]> pdf(byte[] bytes, String name) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .header("Content-Type", "application/pdf").header("Cache-Control", "no-store").body(bytes);
    }

    private UUID getPortalUserId() {
        return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString());
    }
}