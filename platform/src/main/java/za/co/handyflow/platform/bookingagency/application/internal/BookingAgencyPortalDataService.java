package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.*;
import za.co.handyflow.platform.bookingagency.domain.repository.*;
import za.co.handyflow.platform.bookingagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * What a client's own portal users may see: their diary and bookings (with the customers' details, decision D3, every look recorded
 * in the access log), services, staff, invoices and their PDFs, and a monthly activity report. Everything goes through
 * {@link #requireAccess}: a live grant for this client, and the booking agency module still active for the agency.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAgencyPortalDataService {

    private final BookPortalAccessGrantRepository grantRepo;
    private final BookAgencyClientRepository clientRepo;
    private final BookAgencyResourceRepository resourceRepo;
    private final BookAgencyOfferingRepository offeringRepo;
    private final BookAgencyBookingRepository bookingRepo;
    private final BookAgencyInvoiceRepository invoiceRepo;
    private final BookAgencyCreditNoteRepository creditRepo;
    private final za.co.handyflow.platform.billing.FeatureGuard featureGuard;
    private final AccessLogService accessLog;
    private final AgencyDocumentService documents;
    private final AgencyMailer agencyMailer;
    private final BookingAgencyMessageService messageService;
    private final BookingAgencyInteractionService interactionService;
    private final BookingAgencyRulebookService rulebookService;

    @Transactional(readOnly = true)
    public List<PortalClientSummaryResponse> getMyClients(UUID portalUserId) {
        return grantRepo.findActiveGrantsForUser(portalUserId).stream()
                // A deleted client no longer shows in the portal.
                .filter(g -> featureGuard.hasModuleFor(TenantId.of(g.getTenantId()), "bookingagency"))
                .map(g -> clientRepo.findActiveById(g.getTenantId(), g.getClientId())
                        .map(c -> new PortalClientSummaryResponse(c.getId(), c.getTradingName(),
                                c.isRequiresApproval() ? bookingRepo.countWaiting(c.getId(), java.time.LocalDateTime.now(ReminderRules.zone(c.getTimezone()))) : 0))
                        .orElse(null))
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ResourceResponse> getMyResources(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        return resourceRepo.findActiveByClient(clientId).stream().map(this::toResourceResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<OfferingResponse> getMyOfferings(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        return offeringRepo.findActiveByClient(clientId).stream().map(this::toOfferingResponse).toList();
    }

    @Transactional(readOnly = true)
    public Page<BookingResponse> getMyBookings(UUID portalUserId, UUID clientId, Pageable pageable) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_LIST_VIEW, "Bookings list");
        return bookingRepo.findByClient(clientId, pageable).map(b -> {
            String resourceName = resourceRepo.findById(b.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
            String offeringName = offeringRepo.findById(b.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
            return toBookingResponse(b, resourceName, offeringName);
        });
    }

    /** Invoices sent to this client (drafts are not shown). */
    @Transactional(readOnly = true)
    public List<BookAgencyInvoiceResponse> getMyInvoices(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        clientRepo.findActiveById(grant.getTenantId(), clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        return invoiceRepo.findIssuedByClient(clientId).stream()
                .map(inv -> new BookAgencyInvoiceResponse(inv.getId(), inv.getInvoiceNumber(), inv.getDescription(),
                        inv.getPeriodStart(), inv.getPeriodEnd(), inv.getInvoiceDate(), inv.getDueDate(),
                        inv.getSubtotal(), inv.getVatAmount(), inv.getTotal(), inv.getAmountPaid(), inv.netCredit(), inv.balance(),
                        inv.getStatus(), inv.getSentAt(), inv.getPaidAt(), null, null, inv.getVatType(), inv.getVatRate(), inv.getVatReason()))
                .toList();
    }

    private BookPortalAccessGrant requireAccess(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = TenantSession.enter(grantRepo.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException(
                        "You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS")), BookPortalAccessGrant::getTenantId);
        if (!featureGuard.hasModuleFor(TenantId.of(grant.getTenantId()), "bookingagency")) {
            throw new HandyFlowException("This portal is not available right now", HttpStatus.FORBIDDEN, "MODULE_NOT_AVAILABLE");
        }
        return grant;
    }

    private static String who(BookPortalAccessGrant grant) { return "Portal: " + grant.getInviteEmail(); }

    /** What the agency handled for this client in a month: counts by outcome and channel, and minutes. No caller details. */
    @Transactional(readOnly = true)
    public InteractionSummaryResponse getMyInteractionSummary(UUID portalUserId, UUID clientId, String month) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_INTERACTIONS_VIEW, "What the agency handled");
        return interactionService.summary(grant.getTenantId(), clientId, month);
    }

    /** Messages the agency took for this client, newest first. Each opening of the list is logged. */
    @Transactional(readOnly = true)
    public List<AgencyMessageResponse> getMyMessages(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_MESSAGES_VIEW, "Messages");
        return messageService.listFor(grant.getTenantId(), clientId, false);
    }

    /** How many messages are still unread, for the badge on the portal tab. */
    @Transactional(readOnly = true)
    public int getMyUnreadMessages(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        return messageService.unreadCount(grant.getTenantId(), clientId);
    }

    /** The client reads a message: it moves from new to read, and the reader is recorded. */
    @Transactional
    public AgencyMessageResponse markMessageRead(UUID portalUserId, UUID clientId, UUID messageId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        AgencyMessageResponse m = messageService.markRead(grant.getTenantId(), clientId, messageId, grant.getInviteEmail());
        accessLog.didAs(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_MESSAGE_READ, "Message from " + m.callerName());
        return m;
    }

    /** The approved rulebook, and the version waiting for the client's decision (never a draft). */
    @Transactional(readOnly = true)
    public RulebookOverviewResponse getMyRulebook(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_RULEBOOK_VIEW, "Rulebook");
        return rulebookService.portalView(grant.getTenantId(), clientId);
    }

    @Transactional
    public RulebookResponse approveMyRulebook(UUID portalUserId, UUID clientId, UUID versionId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        RulebookResponse r = rulebookService.approveByClient(grant.getTenantId(), clientId, versionId, grant.getInviteEmail());
        accessLog.didAs(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_RULEBOOK_APPROVED, "Rulebook version " + r.version() + " approved");
        return r;
    }

    @Transactional
    public RulebookResponse askMyRulebookChanges(UUID portalUserId, UUID clientId, UUID versionId, String comment) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        RulebookResponse r = rulebookService.askChangesByClient(grant.getTenantId(), clientId, versionId, grant.getInviteEmail(), comment);
        accessLog.didAs(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_RULEBOOK_CHANGES, "Rulebook version " + r.version() + ": changes asked");
        return r;
    }

    /** The client's diary for a run of days (at most 31), earliest first. */
    @Transactional(readOnly = true)
    public List<BookingResponse> getMyDiary(UUID portalUserId, UUID clientId, LocalDate from, LocalDate to) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        if (to.isBefore(from) || from.plusDays(31).isBefore(to)) {
            throw new HandyFlowException("Ask for between 1 and 31 days", HttpStatus.BAD_REQUEST, "BAD_DATE_RANGE");
        }
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_DIARY_VIEW, "Diary " + from + " to " + to);
        Map<UUID, String> resources = new HashMap<>();
        Map<UUID, String> offerings = new HashMap<>();
        return bookingRepo.findDiary(clientId, from.atStartOfDay(), to.plusDays(1).atStartOfDay()).stream().map(b -> toBookingResponse(b,
                resources.computeIfAbsent(b.getResourceId(), k -> resourceRepo.findById(k).map(BookAgencyResource::getName).orElse("Unknown")),
                offerings.computeIfAbsent(b.getOfferingId(), k -> offeringRepo.findById(k).map(BookAgencyOffering::getName).orElse("Unknown")))).toList();
    }

    /** Bookings that wait for the client's approval, soonest first. */
    @Transactional(readOnly = true)
    public List<BookingResponse> getMyWaiting(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        BookAgencyClient client = clientRepo.findActiveById(grant.getTenantId(), clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        Map<UUID, String> resources = new HashMap<>();
        Map<UUID, String> offerings = new HashMap<>();
        return bookingRepo.findWaiting(clientId, java.time.LocalDateTime.now(ReminderRules.zone(client.getTimezone()))).stream().map(b -> toBookingResponse(b,
                resources.computeIfAbsent(b.getResourceId(), k -> resourceRepo.findById(k).map(BookAgencyResource::getName).orElse("Unknown")),
                offerings.computeIfAbsent(b.getOfferingId(), k -> offeringRepo.findById(k).map(BookAgencyOffering::getName).orElse("Unknown")))).toList();
    }

    /** The client approves a booking that was waiting for them. The customer is then sent the confirmation. */
    @Transactional
    public BookingResponse approveBooking(UUID portalUserId, UUID clientId, UUID bookingId) {
        return decide(portalUserId, clientId, bookingId, true, null);
    }

    /** The client declines a waiting booking. The slot is free again and the customer is told it is cancelled. */
    @Transactional
    public BookingResponse declineBooking(UUID portalUserId, UUID clientId, UUID bookingId, String reason) {
        return decide(portalUserId, clientId, bookingId, false, reason);
    }

    /** The client asks the agency to cancel or move a confirmed booking. The booking does not change; the agency is emailed and decides. */
    @Transactional
    public BookingResponse requestChange(UUID portalUserId, UUID clientId, UUID bookingId, String type, String note) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        BookAgencyClient client = clientRepo.findActiveById(grant.getTenantId(), clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        BookAgencyBooking booking = bookingRepo.findByTenantAndId(grant.getTenantId(), bookingId)
                .filter(b -> clientId.equals(b.getClientId()))
                .orElseThrow(() -> new HandyFlowException("That booking was not found", HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND"));
        String problem = ChangeRequestRules.problem(booking.getStatus(), booking.getStartDatetime(),
                java.time.LocalDateTime.now(ReminderRules.zone(client.getTimezone())), booking.getChangeRequestType(), type, note);
        if (problem != null) throw new HandyFlowException(ChangeRequestRules.message(problem), HttpStatus.CONFLICT, problem);
        String by = who(grant);
        booking.requestChange(type, ChangeRequestRules.clean(note), by);
        bookingRepo.save(booking);
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        agencyMailer.changeRequest(client, booking, offeringName, documents.identity(TenantId.of(grant.getTenantId())), ChangeRequestRules.CANCEL.equals(type));
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, by, AccessLogService.PORTAL_CHANGE_REQUESTED, type + " " + booking.getBookingNumber());
        return toBookingResponse(booking, resourceName, offeringName);
    }

    private BookingResponse decide(UUID portalUserId, UUID clientId, UUID bookingId, boolean approve, String reason) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        BookAgencyClient client = clientRepo.findActiveById(grant.getTenantId(), clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        BookAgencyBooking booking = bookingRepo.findByTenantAndId(grant.getTenantId(), bookingId)
                .filter(b -> clientId.equals(b.getClientId()))
                .orElseThrow(() -> new HandyFlowException("That booking was not found", HttpStatus.NOT_FOUND, "BOOKING_NOT_FOUND"));
        String problem = ApprovalRules.problem(booking.getStatus(), booking.getStartDatetime(), java.time.LocalDateTime.now(ReminderRules.zone(client.getTimezone())), approve);
        if (problem != null) throw new HandyFlowException(ApprovalRules.message(problem), HttpStatus.CONFLICT, problem);
        String by = who(grant);
        if (approve) booking.approve(by); else booking.decline(ApprovalRules.declineReason(reason), by);
        bookingRepo.save(booking);
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        agencyMailer.booking(approve ? AgencyEmailText.Kind.CONFIRMED : AgencyEmailText.Kind.CANCELLED, client, booking, resourceName, offeringName);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, by,
                approve ? AccessLogService.PORTAL_BOOKING_APPROVED : AccessLogService.PORTAL_BOOKING_DECLINED, booking.getBookingNumber());
        return toBookingResponse(booking, resourceName, offeringName);
    }

    /** What was booked for the client in one month. Counts only: no customer details. */
    @Transactional(readOnly = true)
    public ActivityRules.Summary getMyActivity(UUID portalUserId, UUID clientId, YearMonth month) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), clientId, portalUserId, who(grant), AccessLogService.PORTAL_REPORT_VIEW, "Report " + month);
        Map<UUID, String> resources = new HashMap<>();
        Map<UUID, String> offerings = new HashMap<>();
        List<ActivityRules.Row> rows = bookingRepo.findDiary(clientId, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay()).stream()
                .map(b -> new ActivityRules.Row(b.getStatus(), b.getStartDatetime(),
                        offerings.computeIfAbsent(b.getOfferingId(), k -> offeringRepo.findById(k).map(BookAgencyOffering::getName).orElse("Unknown")),
                        resources.computeIfAbsent(b.getResourceId(), k -> resourceRepo.findById(k).map(BookAgencyResource::getName).orElse("Unknown"))))
                .toList();
        return ActivityRules.summarise(rows);
    }

    /** The PDF of one invoice the agency has sent this client. A draft, or an invoice voided before it was ever sent, is not theirs to see. */
    @Transactional(readOnly = true)
    public byte[] getMyInvoicePdf(UUID portalUserId, UUID invoiceId) {
        BookAgencyInvoice inv = invoiceRepo.findById(invoiceId)
                .orElseThrow(() -> new HandyFlowException("Invoice not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        BookPortalAccessGrant grant = requireAccess(portalUserId, inv.getClientId());
        boolean visible = grant.getTenantId().equals(inv.getTenantId())
                && !InvoiceRules.DRAFT.equals(inv.getStatus())
                && !(InvoiceRules.VOID.equals(inv.getStatus()) && inv.getSentAt() == null);
        if (!visible) throw new HandyFlowException("Invoice not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return documents.invoicePdf(TenantId.of(grant.getTenantId()), invoiceId);
    }

    /** Credit notes issued to this client, newest first. */
    @Transactional(readOnly = true)
    public List<PortalCreditNoteResponse> getMyCreditNotes(UUID portalUserId, UUID clientId) {
        requireAccess(portalUserId, clientId);
        Map<UUID, String> numbers = new HashMap<>();
        return creditRepo.findByClient(clientId).stream().map(c -> new PortalCreditNoteResponse(c.getId(), c.getInvoiceId(),
                numbers.computeIfAbsent(c.getInvoiceId(), k -> invoiceRepo.findById(k).map(BookAgencyInvoice::getInvoiceNumber).orElse("")),
                c.getCreditNumber(), c.getIssueDate(), c.getReason(), c.getTotal())).toList();
    }

    /** The PDF of one credit note issued to this client. */
    @Transactional(readOnly = true)
    public byte[] getMyCreditNotePdf(UUID portalUserId, UUID creditNoteId) {
        BookAgencyCreditNote note = creditRepo.findById(creditNoteId)
                .orElseThrow(() -> new HandyFlowException("Credit note not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        BookPortalAccessGrant grant = requireAccess(portalUserId, note.getClientId());
        if (!grant.getTenantId().equals(note.getTenantId())) throw new HandyFlowException("Credit note not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        accessLog.viewedBy(TenantId.of(grant.getTenantId()), note.getClientId(), portalUserId, who(grant), AccessLogService.PORTAL_CREDIT_NOTE_PDF, note.getCreditNumber());
        return documents.creditNotePdf(TenantId.of(grant.getTenantId()), creditNoteId);
    }

    /** What the client owes today, as a PDF. */
    @Transactional(readOnly = true)
    public byte[] getMyStatementPdf(UUID portalUserId, UUID clientId) {
        BookPortalAccessGrant grant = requireAccess(portalUserId, clientId);
        return documents.statementPdf(TenantId.of(grant.getTenantId()), clientId, null);
    }

    private ResourceResponse toResourceResponse(BookAgencyResource r) {
        return new ResourceResponse(r.getId(), r.getClientId(), r.getName(), r.getRoleDescription(),
                r.getWorkingHoursStart(), r.getWorkingHoursEnd(), r.isActive());
    }

    private OfferingResponse toOfferingResponse(BookAgencyOffering o) {
        return new OfferingResponse(o.getId(), o.getClientId(), o.getName(), o.getDurationMinutes(),
                o.getBufferMinutes(), o.getPrice(), o.isActive());
    }

    private BookingResponse toBookingResponse(BookAgencyBooking b, String resourceName, String offeringName) {
        return new BookingResponse(b.getId(), b.getBookingNumber(), b.getClientId(),
                b.getResourceId(), resourceName, b.getOfferingId(), offeringName,
                b.getCustomerName(), b.getCustomerPhone(), b.getCustomerEmail(),
                b.getStartDatetime(), b.getEndDatetime(), b.getStatus(), b.getNotes(), b.getCreatedAt(),
                b.getBufferMinutes(), b.getCancelReason(), null, b.getRescheduledCount(),
                b.getChangeRequestType(), b.getChangeRequestNote(), b.getChangeRequestedAt());
    }
}