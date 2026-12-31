package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.bookingagency.domain.model.*;
import za.co.handyflow.platform.bookingagency.domain.repository.*;
import za.co.handyflow.platform.bookingagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.InvoiceVat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Foundation layer only — practice profile and client portfolio CRUD.
 * Bookable resources, the slot/booking engine, and billing are separate,
 * later services — see this module's own package-info.java for the
 * full planned layer list and the open billing-model question.
 * <p>
 * FIX: backlog 1.6 — generateInvoice()/recordPayment() now post to the
 * general ledger via AccountingFacade. Same proven pattern already
 * applied to Invoicing/Clinic: revenue recognized at invoice
 * generation, payment posted with a bankAccountId-optional gate (logs
 * and skips rather than guessing a default account when absent).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookingAgencyService {

    private final BookAgencyProfileRepository profileRepo;
    private final AgencyMailer agencyMailer;
    private final AccessLogService accessLog;
    private final AgencyDocumentService documents;
    private final BookAgencyClientRepository clientRepo;
    private final BookPortalAccessGrantRepository portalGrantRepo;
    private final za.co.handyflow.platform.shared.EmailService emailService;
    private final BookAgencyResourceRepository resourceRepo;
    private final BookAgencyOfferingRepository offeringRepo;
    private final BookAgencyBookingRepository bookingRepo;
    private final za.co.handyflow.platform.shared.TenantSequenceService sequenceService;
    private final BookingAgencyScheduleService schedule;
    private final BookAgencyInvoiceRepository invoiceRepo;
    private final BookAgencyPaymentRepository paymentRepo;
    private final BookAgencyInvoiceLineRepository lineRepo;
    private final BookAgencyCreditNoteRepository creditRepo;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    // FIX: backlog 1.6 — the shared AccountingFacade. Direct call, no
    // event indirection — confirmed no circular dependency.
    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    private final InvoiceVat vat;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private static final String AR_ACCOUNT_CODE      = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE      = "2100";

    // ── Agency profile ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public BookAgencyProfileResponse getProfile(TenantId tenantId) {
        BookAgencyProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyProfile", tenantId.getValue().toString()));
        return toProfileResponse(profile);
    }

    @Transactional
    public BookAgencyProfileResponse upsertProfile(TenantId tenantId, UpdateBookAgencyProfileRequest req) {
        BookAgencyProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseGet(() -> BookAgencyProfile.create(tenantId.getValue(), req.agencyName()));
        profile.update(req.agencyName(), req.registrationNumber(), req.email(), req.phone(),
                req.physicalAddress(), req.logoUrl());
        profile.updateBilling(req.vatNumber(), req.bankName(), req.bankAccountHolder(), req.bankAccountNumber(),
                req.bankBranchCode(), req.invoiceTerms());
        profileRepo.save(profile);
        log.info("Booking agency profile upserted tenant={} agencyName={}", tenantId.getValue(), req.agencyName());
        return toProfileResponse(profile);
    }

    // ── Client portfolio ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<BookAgencyClientResponse> getClients(TenantId tenantId, Pageable pageable) {
        return clientRepo.findAllActive(tenantId.getValue(), pageable).map(this::toClientResponse);
    }

    /** Finds clients for an agent by dialled number or name: best first, at most 10. Looks at the first 500 active clients. */
    @Transactional(readOnly = true)
    public List<ClientLookupResponse> lookupClients(TenantId tenantId, String query) {
        var all = clientRepo.findAllActive(tenantId.getValue(), org.springframework.data.domain.PageRequest.of(0, 500)).getContent();
        var byId = new java.util.HashMap<UUID, BookAgencyClient>();
        var candidates = new java.util.ArrayList<ClientLookupRules.Candidate>();
        for (BookAgencyClient c : all) {
            byId.put(c.getId(), c);
            candidates.add(new ClientLookupRules.Candidate(c.getId(), c.getTradingName(), c.getContactName(), c.getContactPhone(), c.getAnsweringNumber()));
        }
        return ClientLookupRules.rank(query, candidates, 10).stream().map(m -> {
            BookAgencyClient c = byId.get(m.client().id());
            return new ClientLookupResponse(c.getId(), c.getTradingName(), c.getBusinessType(), c.getContactName(), c.getContactPhone(), c.getAnsweringNumber(), c.getStatus(), m.matchedOn());
        }).toList();
    }

    @Transactional(readOnly = true)
    public BookAgencyClientResponse getClient(TenantId tenantId, UUID id) {
        return toClientResponse(findActiveClient(tenantId, id));
    }

    @Transactional
    public BookAgencyClientResponse createClient(TenantId tenantId, CreateBookAgencyClientRequest req) {
        BookAgencyClient client = BookAgencyClient.create(tenantId.getValue(), req.tradingName(),
                req.businessType(), req.timezone(), req.contactName(), req.contactEmail(), req.contactPhone());
        if (req.monthlyRetainerAmount() != null) client.setMonthlyRetainerAmount(req.monthlyRetainerAmount());
        client.setBillingTerms(req.includedBookings(), req.extraBookingFee());
        client.setInteractionTerms(req.includedInteractions(), req.interactionFee(), req.minuteFee());
        client.setAnsweringNumber(req.answeringNumber());
        client.setCustomerReminders(req.customerReminders());
        client.setCustomerSelfService(req.customerSelfService());
        client.setRequiresApproval(req.requiresApproval());
        requireApprovalEmail(client);
        if (req.notes() != null && !req.notes().isBlank()) client.update(client.getTradingName(), null, null, null, null, null, req.notes());
        clientRepo.save(client);
        log.info("Booking agency client created tenant={} client={}", tenantId.getValue(), req.tradingName());
        return toClientResponse(client);
    }

    /** Approval requests are emailed to the client's contact, so a client that needs approval must have an address. */
    private static void requireApprovalEmail(BookAgencyClient client) {
        if (client.isRequiresApproval() && (client.getContactEmail() == null || client.getContactEmail().isBlank())) {
            throw new HandyFlowException("Add the client's contact email first: approval requests are sent there.", HttpStatus.UNPROCESSABLE_ENTITY, "APPROVAL_NEEDS_EMAIL");
        }
    }

    @Transactional
    public BookAgencyClientResponse updateClient(TenantId tenantId, UUID id, CreateBookAgencyClientRequest req) {
        BookAgencyClient client = findActiveClient(tenantId, id);
        client.update(req.tradingName(), req.businessType(), req.timezone(),
                req.contactName(), req.contactEmail(), req.contactPhone(), req.notes());
        if (req.monthlyRetainerAmount() != null) client.setMonthlyRetainerAmount(req.monthlyRetainerAmount());
        client.setBillingTerms(req.includedBookings(), req.extraBookingFee());
        client.setInteractionTerms(req.includedInteractions(), req.interactionFee(), req.minuteFee());
        if (Boolean.TRUE.equals(req.clearBlankBilling())) {
            client.clearBillingTermsNotGiven(req.monthlyRetainerAmount(), req.includedBookings(), req.extraBookingFee());
            client.clearInteractionTermsNotGiven(req.includedInteractions(), req.interactionFee(), req.minuteFee());
        }
        client.setCustomerReminders(req.customerReminders());
        client.setCustomerSelfService(req.customerSelfService());
        client.setRequiresApproval(req.requiresApproval());
        requireApprovalEmail(client);
        clientRepo.save(client);
        return toClientResponse(client);
    }

    @Transactional
    public BookAgencyClientResponse deactivateClient(TenantId tenantId, UUID id) {
        BookAgencyClient client = findActiveClient(tenantId, id);
        if ("INACTIVE".equals(client.getStatus())) {
            throw new HandyFlowException("Client is already inactive", HttpStatus.BAD_REQUEST, "ALREADY_INACTIVE");
        }
        client.deactivate();
        clientRepo.save(client);
        log.info("Booking agency client deactivated tenant={} client={}", tenantId.getValue(), id);
        return toClientResponse(client);
    }

    @Transactional
    public BookAgencyClientResponse reactivateClient(TenantId tenantId, UUID id) {
        BookAgencyClient client = findActiveClient(tenantId, id);
        client.reactivate();
        clientRepo.save(client);
        return toClientResponse(client);
    }

    @Transactional
    public void deleteClient(TenantId tenantId, UUID id) {
        BookAgencyClient client = findActiveClient(tenantId, id);
        client.softDelete();
        clientRepo.save(client);
        log.info("Booking agency client deleted tenant={} client={}", tenantId.getValue(), id);
    }

    @Transactional
    public PortalAccessGrantResponse invitePortalUser(TenantId tenantId, UUID clientId, String rawEmail, UUID invitedBy) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        String email = PortalInviteRules.cleanEmail(rawEmail);

        boolean alreadyGranted = portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .anyMatch(g -> g.getInviteEmail().equalsIgnoreCase(email) && !"REVOKED".equals(g.getStatus()));
        if (alreadyGranted) {
            throw new HandyFlowException("This email already has a pending or active invite for this client. Use \"Send again\" if they have not joined yet.",
                    HttpStatus.CONFLICT, "ALREADY_INVITED");
        }

        BookPortalAccessGrant grant = BookPortalAccessGrant.createInvite(tenantId.getValue(), clientId, email, invitedBy);
        portalGrantRepo.save(grant);
        sendPortalInvite(client, grant);
        accessLog.did(tenantId, clientId, null, AccessLogService.PORTAL_INVITED, email);

        log.info("Booking agency portal invite sent for client={}", clientId);
        return toGrantResponse(grant);
    }

    /** Sends the person a new link (the old one stops working) and gives them 7 more days. Not for someone who has joined. */
    @Transactional
    public PortalAccessGrantResponse resendPortalInvite(TenantId tenantId, UUID clientId, UUID grantId) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        BookPortalAccessGrant grant = findGrantOfClient(tenantId, clientId, grantId);
        String state = PortalInviteRules.state(grant.getStatus(), grant.getInviteTokenExpiresAt(), java.time.Instant.now());
        if (!PortalInviteRules.canResend(state)) {
            throw new HandyFlowException("This person has already joined or was removed, so there is nothing to send again.",
                    HttpStatus.CONFLICT, "INVITE_NOT_RESENDABLE");
        }
        grant.renewInvite();
        portalGrantRepo.save(grant);
        sendPortalInvite(client, grant);
        accessLog.did(tenantId, clientId, null, AccessLogService.PORTAL_INVITE_RESENT, grant.getInviteEmail());
        return toGrantResponse(grant);
    }

    private void sendPortalInvite(BookAgencyClient client, BookPortalAccessGrant grant) {
        emailService.send(grant.getInviteEmail(), client.getTradingName() + " has invited you to their booking portal",
                za.co.handyflow.platform.shared.EmailTemplates.portalInvite(
                        client.getTradingName(), "Booking Agency",
                        frontendUrl + "/booking-agency/portal/auth/accept-invite?token=" + grant.getInviteToken()));
    }

    private BookPortalAccessGrant findGrantOfClient(TenantId tenantId, UUID clientId, UUID grantId) {
        BookPortalAccessGrant grant = portalGrantRepo.findByTenantIdAndId(tenantId.getValue(), grantId)
                .orElseThrow(() -> new ResourceNotFoundException("PortalAccessGrant", grantId.toString()));
        if (!grant.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("PortalAccessGrant", grantId.toString());
        }
        return grant;
    }

    @Transactional(readOnly = true)
    public List<PortalAccessGrantResponse> getPortalAccessGrants(TenantId tenantId, UUID clientId) {
        findActiveClient(tenantId, clientId);
        return portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .map(this::toGrantResponse).toList();
    }

    @Transactional
    public PortalAccessGrantResponse revokePortalAccess(TenantId tenantId, UUID clientId, UUID grantId, UUID revokedBy) {
        findActiveClient(tenantId, clientId);
        BookPortalAccessGrant grant = findGrantOfClient(tenantId, clientId, grantId);
        if ("REVOKED".equals(grant.getStatus())) {
            throw new HandyFlowException("This person's access was already removed.", HttpStatus.CONFLICT, "ALREADY_REMOVED");
        }
        grant.revoke(revokedBy);
        portalGrantRepo.save(grant);
        accessLog.did(tenantId, clientId, null, AccessLogService.PORTAL_REMOVED, grant.getInviteEmail());
        return toGrantResponse(grant);
    }

    @Transactional
    public ResourceResponse createResource(TenantId tenantId, CreateResourceRequest req) {
        findActiveClient(tenantId, req.clientId()); // ownership check
        BookAgencyResource resource = BookAgencyResource.create(tenantId.getValue(), req.clientId(),
                req.name(), req.roleDescription(), req.workingHoursStart(), req.workingHoursEnd());
        resourceRepo.save(resource);
        return toResourceResponse(resource);
    }

    @Transactional(readOnly = true)
    public List<ResourceResponse> getResourcesForClient(TenantId tenantId, UUID clientId) {
        findActiveClient(tenantId, clientId);
        return resourceRepo.findActiveByClient(clientId).stream().map(this::toResourceResponse).toList();
    }

    @Transactional
    public ResourceResponse updateResource(TenantId tenantId, UUID id, CreateResourceRequest req) {
        BookAgencyResource resource = findResource(tenantId, id);
        resource.update(req.name(), req.roleDescription(), req.workingHoursStart(), req.workingHoursEnd());
        resourceRepo.save(resource);
        return toResourceResponse(resource);
    }

    @Transactional
    public ResourceResponse deactivateResource(TenantId tenantId, UUID id) {
        BookAgencyResource resource = findResource(tenantId, id);
        resource.deactivate();
        resourceRepo.save(resource);
        return toResourceResponse(resource);
    }

    @Transactional
    public ResourceResponse reactivateResource(TenantId tenantId, UUID id) {
        BookAgencyResource resource = findResource(tenantId, id);
        resource.reactivate();
        resourceRepo.save(resource);
        return toResourceResponse(resource);
    }

    @Transactional
    public OfferingResponse createOffering(TenantId tenantId, CreateOfferingRequest req) {
        findActiveClient(tenantId, req.clientId());
        BookAgencyOffering offering = BookAgencyOffering.create(tenantId.getValue(), req.clientId(),
                req.name(), req.durationMinutes(), req.bufferMinutes(), req.price());
        offeringRepo.save(offering);
        return toOfferingResponse(offering);
    }

    @Transactional(readOnly = true)
    public List<OfferingResponse> getOfferingsForClient(TenantId tenantId, UUID clientId) {
        findActiveClient(tenantId, clientId);
        return offeringRepo.findActiveByClient(clientId).stream().map(this::toOfferingResponse).toList();
    }

    @Transactional
    public OfferingResponse updateOffering(TenantId tenantId, UUID id, CreateOfferingRequest req) {
        BookAgencyOffering offering = findOffering(tenantId, id);
        offering.update(req.name(), req.durationMinutes(), req.bufferMinutes(), req.price());
        offeringRepo.save(offering);
        return toOfferingResponse(offering);
    }

    @Transactional
    public OfferingResponse deactivateOffering(TenantId tenantId, UUID id) {
        BookAgencyOffering offering = findOffering(tenantId, id);
        offering.deactivate();
        offeringRepo.save(offering);
        return toOfferingResponse(offering);
    }


    /**
     * Makes a booking. Times are the client's own wall-clock time. The booking must fall on a day the resource works, inside its hours and
     * outside its break, not on a closure, not in the past (see {@link SchedulingRules}), and must not clash with another booking
     * (a booking blocks its length plus the buffer after it). The resource row is locked while this runs, so two agents booking the same
     * slot at once are handled one after the other.
     */
    @Transactional
    public BookingResponse createBooking(TenantId tenantId, UUID clientId, CreateBookingRequest req, UUID madeBy) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        // Locks the resource row until this booking is saved, so two agents booking the same slot at once are handled one after the other.
        BookAgencyResource resource = resourceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), req.resourceId())
                .orElseThrow(() -> new ResourceNotFoundException("Resource", req.resourceId().toString()));
        if (!clientId.equals(resource.getClientId())) {
            throw new HandyFlowException("This resource belongs to a different client", HttpStatus.BAD_REQUEST, "RESOURCE_WRONG_CLIENT");
        }
        if (!resource.isActive()) {
            throw new HandyFlowException("This resource is not active", HttpStatus.BAD_REQUEST, "RESOURCE_INACTIVE");
        }
        BookAgencyOffering offering = findOffering(tenantId, req.offeringId());
        if (!clientId.equals(offering.getClientId())) {
            throw new HandyFlowException("This offering belongs to a different client", HttpStatus.BAD_REQUEST, "OFFERING_WRONG_CLIENT");
        }
        if (!offering.isActive()) {
            throw new HandyFlowException("This offering is not active", HttpStatus.BAD_REQUEST, "OFFERING_INACTIVE");
        }

        // The booking is the real length of the service; the buffer is kept apart and blocks the diary after it.
        LocalDateTime start = req.startDatetime();
        LocalDateTime end = start.plusMinutes(offering.getDurationMinutes());
        LocalDateTime blockedUntil = SchedulingRules.blockedUntil(end, offering.getBufferMinutes());

        schedule.requireBookable(client, resource, start, end);
        if (schedule.clashes(req.resourceId(), start, blockedUntil, null)) {
            throw new HandyFlowException("This resource is already booked during that time",
                    HttpStatus.CONFLICT, "SLOT_CONFLICT");
        }

        // One running number for the whole agency (not per client), so two clients never share a booking number.
        String bookingNumber = "BK" + String.format("%05d", sequenceService.nextValue(tenantId, "BOOKINGAGENCY_BOOKING"));

        BookAgencyBooking booking = BookAgencyBooking.create(tenantId.getValue(), clientId,
                req.resourceId(), req.offeringId(), bookingNumber, req.customerName(),
                req.customerPhone(), req.customerEmail(), start, end, req.notes());
        booking.recordMadeBy(madeBy, offering.getBufferMinutes());
        // A client that wants to approve its bookings gets them as PENDING: the slot is held, the customer is told nothing yet, the client is asked.
        boolean waiting = client.isRequiresApproval();
        if (waiting) booking.markPending();
        bookingRepo.save(booking);
        log.info("Booking created tenant={} client={} customer={} resource={} start={} waiting={}",
                tenantId.getValue(), clientId, req.customerName(), resource.getName(), start, waiting);
        if (waiting) agencyMailer.approvalRequest(client, booking, offering.getName(), documents.identity(tenantId));
        else agencyMailer.booking(AgencyEmailText.Kind.CONFIRMED, client, booking, resource.getName(), offering.getName());
        accessLog.did(tenantId, clientId, booking.getId(), AccessLogService.BOOKING_CREATED, booking.getBookingNumber());
        return toBookingResponse(booking, resource.getName(), offering.getName());
    }

    @Transactional(readOnly = true)
    public Page<BookingResponse> getBookingsForClient(TenantId tenantId, UUID clientId, Pageable pageable) {
        findActiveClient(tenantId, clientId);
        accessLog.viewed(tenantId, clientId, AccessLogService.LIST_VIEW, "Bookings list");
        return bookingRepo.findByClient(clientId, pageable).map(b -> {
            String resourceName = resourceRepo.findById(b.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
            String offeringName = offeringRepo.findById(b.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
            return toBookingResponse(b, resourceName, offeringName);
        });
    }

    /** The diary of one client for a run of days (at most 31): every booking that starts in it, earliest first. */
    @Transactional(readOnly = true)
    public List<BookingResponse> getDiary(TenantId tenantId, UUID clientId, java.time.LocalDate from, java.time.LocalDate to) {
        findActiveClient(tenantId, clientId);
        if (to.isBefore(from) || from.plusDays(31).isBefore(to)) {
            throw new HandyFlowException("Ask for between 1 and 31 days", HttpStatus.BAD_REQUEST, "BAD_DATE_RANGE");
        }
        accessLog.viewed(tenantId, clientId, AccessLogService.DIARY_VIEW, "Diary " + from + " to " + to);
        java.util.Map<UUID, String> resources = new java.util.HashMap<>();
        java.util.Map<UUID, String> offerings = new java.util.HashMap<>();
        return bookingRepo.findDiary(clientId, from.atStartOfDay(), to.plusDays(1).atStartOfDay()).stream().map(b -> {
            String rn = resources.computeIfAbsent(b.getResourceId(), k -> resourceRepo.findById(k).map(BookAgencyResource::getName).orElse("Unknown"));
            String on = offerings.computeIfAbsent(b.getOfferingId(), k -> offeringRepo.findById(k).map(BookAgencyOffering::getName).orElse("Unknown"));
            return toBookingResponse(b, rn, on);
        }).toList();
    }

    /**
     * One day across every client, earliest first (at most 300). Times are each client's own wall-clock times. The view is written to each
     * client's access log, because it shows their customers' details.
     */
    @Transactional
    public List<TodayBookingResponse> getDay(TenantId tenantId, java.time.LocalDate date) {
        java.util.Map<UUID, BookAgencyClient> clients = new java.util.HashMap<>();
        java.util.Map<UUID, String> resources = new java.util.HashMap<>();
        java.util.Map<UUID, String> offerings = new java.util.HashMap<>();
        java.util.Set<UUID> logged = new java.util.HashSet<>();
        List<TodayBookingResponse> out = new java.util.ArrayList<>();
        for (BookAgencyBooking b : bookingRepo.findAcrossClients(tenantId.getValue(), date.atStartOfDay(), date.plusDays(1).atStartOfDay(), org.springframework.data.domain.PageRequest.of(0, 300))) {
            BookAgencyClient c = clients.computeIfAbsent(b.getClientId(), k -> clientRepo.findActiveById(tenantId.getValue(), k).orElse(null));
            if (c == null) continue;   // a removed client's bookings are not shown
            if (logged.add(c.getId())) accessLog.viewed(tenantId, c.getId(), AccessLogService.DIARY_VIEW, "Day view " + date);
            String rn = resources.computeIfAbsent(b.getResourceId(), k -> resourceRepo.findById(k).map(BookAgencyResource::getName).orElse("Unknown"));
            String on = offerings.computeIfAbsent(b.getOfferingId(), k -> offeringRepo.findById(k).map(BookAgencyOffering::getName).orElse("Unknown"));
            out.add(new TodayBookingResponse(c.getId(), c.getTradingName(), c.getTimezone(), toBookingResponse(b, rn, on)));
        }
        return out;
    }

    /** The agency confirms a waiting booking for the client, for example after the client said yes on the phone. */
    @Transactional
    public BookingResponse confirmBookingForClient(TenantId tenantId, UUID id, String userName) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        BookAgencyClient client = findActiveClient(tenantId, booking.getClientId());
        String problem = ApprovalRules.problem(booking.getStatus(), booking.getStartDatetime(),
                java.time.LocalDateTime.now(ReminderRules.zone(client.getTimezone())), true);
        if (problem != null) throw new HandyFlowException(ApprovalRules.message(problem), HttpStatus.CONFLICT, problem);
        booking.approve((userName == null || userName.isBlank() ? "The agency" : userName) + " (for the client)");
        bookingRepo.save(booking);
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        agencyMailer.booking(AgencyEmailText.Kind.CONFIRMED, client, booking, resourceName, offeringName);
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.BOOKING_CONFIRMED_FOR_CLIENT, booking.getBookingNumber());
        return toBookingResponse(booking, resourceName, offeringName);
    }

    /** The agency leaves the booking as it is and clears the client's request. */
    @Transactional
    public BookingResponse dismissChangeRequest(TenantId tenantId, UUID id) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        booking.clearChangeRequest();
        bookingRepo.save(booking);
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.CHANGE_REQUEST_DISMISSED, booking.getBookingNumber());
        return toBookingResponse(booking, resourceName, offeringName);
    }

    @Transactional
    public BookingResponse cancelBooking(TenantId tenantId, UUID id, String reason, UUID by) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        boolean customerWasTold = !"PENDING".equals(booking.getStatus()); // a waiting booking was never confirmed to the customer
        booking.cancel(reason, by);
        bookingRepo.save(booking);
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        if (customerWasTold) clientRepo.findActiveById(tenantId.getValue(), booking.getClientId())
                .ifPresent(c -> agencyMailer.booking(AgencyEmailText.Kind.CANCELLED, c, booking, resourceName, offeringName));
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.BOOKING_CANCELLED, booking.getBookingNumber());
        return toBookingResponse(booking, resourceName, offeringName);
    }

    /** Moves a confirmed booking to another time (and optionally another resource of the same client). Same checks as a new booking. */
    @Transactional
    public BookingResponse rescheduleBooking(TenantId tenantId, UUID id, java.time.LocalDateTime newStart, UUID newResourceId, UUID by) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        BookAgencyClient client = findActiveClient(tenantId, booking.getClientId());
        UUID resourceId = newResourceId != null ? newResourceId : booking.getResourceId();
        BookAgencyResource resource = resourceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), resourceId)
                .orElseThrow(() -> new ResourceNotFoundException("Resource", resourceId.toString()));
        if (!booking.getClientId().equals(resource.getClientId())) {
            throw new HandyFlowException("This resource belongs to a different client", HttpStatus.BAD_REQUEST, "RESOURCE_WRONG_CLIENT");
        }
        if (!resource.isActive()) {
            throw new HandyFlowException("This resource is not active", HttpStatus.BAD_REQUEST, "RESOURCE_INACTIVE");
        }
        BookAgencyOffering offering = findOffering(tenantId, booking.getOfferingId());
        LocalDateTime end = newStart.plusMinutes(offering.getDurationMinutes());
        LocalDateTime blockedUntil = SchedulingRules.blockedUntil(end, offering.getBufferMinutes());
        schedule.requireBookable(client, resource, newStart, end);
        if (schedule.clashes(resourceId, newStart, blockedUntil, booking.getId())) {
            throw new HandyFlowException("This resource is already booked during that time", HttpStatus.CONFLICT, "SLOT_CONFLICT");
        }
        boolean waiting = "PENDING".equals(booking.getStatus());
        booking.reschedule(resourceId, newStart, end, offering.getBufferMinutes(), by);
        bookingRepo.save(booking);
        // A waiting booking was never confirmed to the customer: ask the client to approve the new time instead.
        if (waiting) agencyMailer.approvalRequest(client, booking, offering.getName(), documents.identity(tenantId));
        else agencyMailer.booking(AgencyEmailText.Kind.RESCHEDULED, client, booking, resource.getName(), offering.getName());
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.BOOKING_MOVED, booking.getBookingNumber());
        return toBookingResponse(booking, resource.getName(), offering.getName());
    }

    @Transactional
    public BookingResponse completeBooking(TenantId tenantId, UUID id) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        booking.complete();
        bookingRepo.save(booking);
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.BOOKING_COMPLETED, booking.getBookingNumber());
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        return toBookingResponse(booking, resourceName, offeringName);
    }

    @Transactional
    public BookingResponse markNoShow(TenantId tenantId, UUID id) {
        BookAgencyBooking booking = findBooking(tenantId, id);
        booking.markNoShow();
        bookingRepo.save(booking);
        accessLog.did(tenantId, booking.getClientId(), booking.getId(), AccessLogService.BOOKING_NO_SHOW, booking.getBookingNumber());
        String resourceName = resourceRepo.findById(booking.getResourceId()).map(BookAgencyResource::getName).orElse("Unknown");
        String offeringName = offeringRepo.findById(booking.getOfferingId()).map(BookAgencyOffering::getName).orElse("Unknown");
        return toBookingResponse(booking, resourceName, offeringName);
    }

    /**
     * Generates an invoice for one billing period from the client's billing terms (decision D1, hybrid): the monthly retainer, a fee for
     * each booking above the included number, and any one-off lines in the request. Refuses to invoice nothing or a total of zero.
     * One invoice per client and period, enforced here (clean 409) and by uq_booka_invoice_client_period.
     */
    @Transactional
    public BookAgencyInvoiceResponse generateInvoice(TenantId tenantId, UUID clientId, GenerateRetainerInvoiceRequest req) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        if (req.periodEnd().isBefore(req.periodStart())) {
            throw new HandyFlowException("The period end cannot be before the period start", HttpStatus.BAD_REQUEST, "BAD_PERIOD");
        }
        if (invoiceRepo.existsByClientIdAndPeriodStart(clientId, req.periodStart())) {
            throw new HandyFlowException("This client has already been invoiced for this period",
                    HttpStatus.CONFLICT, "ALREADY_INVOICED");
        }

        String monthLabel = monthLabel(req.periodStart());
        List<BillingRules.Line> lines = invoiceLines(client, req.periodStart(), req.periodEnd(), toExtras(req.extraLines()), monthLabel);
        String problem = BillingRules.problem(lines);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "NOTHING_TO_INVOICE");

        BigDecimal subtotal = BillingRules.subtotal(lines);
        InvoiceVat.Result tax = vat.on(tenantId, req.invoiceDate(), InvoiceVat.Before.ticked(req.includeVat()), req.lowerVat(),
                lines.stream().map(l -> new InvoiceVat.Line(InvoiceVat.Supply.BOOKING_AGENCY, l.amount())).toList());

        // One running number for the whole agency: a VAT tax invoice needs a serial number that is never used twice.
        String invoiceNumber = "BAI" + String.format("%05d", sequenceService.nextValue(tenantId, "BOOKINGAGENCY_INVOICE"));
        String description = BillingRules.description(BillingRules.hasRetainer(client.getMonthlyRetainerAmount()), monthLabel);

        BookAgencyInvoice invoice = BookAgencyInvoice.create(tenantId.getValue(), clientId, invoiceNumber,
                description, req.periodStart(), req.periodEnd(), req.invoiceDate(), req.dueDate(), subtotal, tax.vat());
        invoice.recordVat(tax);
        invoiceRepo.save(invoice);
        for (int n = 1; n <= lines.size(); n++) lineRepo.save(BookAgencyInvoiceLine.of(tenantId.getValue(), invoice.getId(), n, lines.get(n - 1)).vat(tax.lines().get(n - 1)));

        // FIX: backlog 1.6 — was previously nothing here; a whole
        // retainer invoice's worth of revenue never reached the general
        // ledger.
        postInvoiceRevenueJournal(tenantId, invoice, subtotal, tax.vat());

        log.info("Generated booking agency invoice={} client={} period={} lines={} amount={}",
                invoiceNumber, clientId, monthLabel, lines.size(), invoice.getTotal());
        return toInvoiceResponse(invoice);
    }

    /** What an invoice for this period would contain, without making it. Billing permission only. */
    @Transactional(readOnly = true)
    public InvoicePreviewResponse previewInvoice(TenantId tenantId, UUID clientId, LocalDate periodStart, LocalDate periodEnd) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        if (periodEnd.isBefore(periodStart)) {
            throw new HandyFlowException("The period end cannot be before the period start", HttpStatus.BAD_REQUEST, "BAD_PERIOD");
        }
        long billable = billableBookings(clientId, periodStart, periodEnd);
        List<BillingRules.Line> lines = invoiceLines(client, periodStart, periodEnd, List.of(), monthLabel(periodStart));
        String problem = BillingRules.problem(lines);
        if (invoiceRepo.existsByClientIdAndPeriodStart(clientId, periodStart)) problem = "This client has already been invoiced for this period.";
        BillingRules.InteractionUsage usage = interactionUsage(client, periodStart, periodEnd);
        return new InvoicePreviewResponse(billable, BillingRules.included(client.getIncludedBookings()),
                BillingRules.extraBookings(client.getIncludedBookings(), client.getExtraBookingFee(), billable),
                lines.stream().map(this::toLineResponse).toList(), BillingRules.subtotal(lines), problem,
                usage.contacts(), BillingRules.extraContacts(interactionTerms(client), usage.contacts()), BillingRules.minutes(usage.seconds()));
    }

    @Transactional(readOnly = true)
    public List<InvoiceLineResponse> getInvoiceLines(TenantId tenantId, UUID invoiceId) {
        invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", invoiceId.toString()));
        return lineRepo.findByInvoice(invoiceId).stream()
                .map(l -> new InvoiceLineResponse(l.getDescription(), l.getUnit(), l.getQuantity(), l.getUnitPrice(), l.getAmount(),
                        l.getVatType(), l.getVatRate(), l.getVatAmount(), l.getVatReason())).toList();
    }

    private long billableBookings(UUID clientId, LocalDate from, LocalDate to) {
        return bookingRepo.countBillable(clientId, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
    }

    private List<BillingRules.Line> invoiceLines(BookAgencyClient client, LocalDate from, LocalDate to, List<BillingRules.ExtraLine> extras, String monthLabel) {
        String bad = BillingRules.extrasProblem(extras);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "BAD_EXTRA_LINE");
        long billable = BillingRules.chargesPerBooking(client.getExtraBookingFee()) ? billableBookings(client.getId(), from, to) : 0;
        BillingRules.InteractionTerms terms = interactionTerms(client);
        return BillingRules.lines(monthLabel, client.getMonthlyRetainerAmount(), client.getIncludedBookings(), client.getExtraBookingFee(), billable,
                terms, interactionUsage(client, from, to), extras);
    }

    private static BillingRules.InteractionTerms interactionTerms(BookAgencyClient c) {
        return new BillingRules.InteractionTerms(c.getIncludedInteractions(), c.getInteractionFee(), c.getMinuteFee());
    }

    /**
     * Contacts handled in the period (calendar days in the client's time zone), from the interaction log. Spam is never counted.
     * Read only when the client pays for contacts or minutes; otherwise nothing is counted.
     */
    private BillingRules.InteractionUsage interactionUsage(BookAgencyClient client, LocalDate from, LocalDate to) {
        if (!BillingRules.needsInteractions(interactionTerms(client))) return new BillingRules.InteractionUsage(0, 0);
        var zone = za.co.handyflow.platform.bookingagency.domain.model.ReminderRules.zone(client.getTimezone());
        java.sql.Timestamp start = java.sql.Timestamp.from(from.atStartOfDay(zone).toInstant());
        java.sql.Timestamp end = java.sql.Timestamp.from(to.plusDays(1).atStartOfDay(zone).toInstant());
        return jdbc.query("""
                SELECT count(*), coalesce(sum(duration_seconds), 0) FROM booka_interactions
                WHERE tenant_id = ? AND client_id = ? AND started_at >= ? AND started_at < ? AND outcome <> 'SPAM'
                """, rs -> rs.next() ? new BillingRules.InteractionUsage(rs.getLong(1), rs.getLong(2)) : new BillingRules.InteractionUsage(0, 0),
                client.getTenantId(), client.getId(), start, end);
    }

    private static List<BillingRules.ExtraLine> toExtras(List<GenerateRetainerInvoiceRequest.ExtraLineRequest> in) {
        if (in == null) return List.of();
        return in.stream().map(e -> new BillingRules.ExtraLine(e.description(), e.quantity(), e.unitPrice())).toList();
    }

    private InvoiceLineResponse toLineResponse(BillingRules.Line l) {
        return new InvoiceLineResponse(l.description(), l.unit(), l.quantity(), l.unitPrice(), l.amount(), null, null, null, null);
    }

    private static String monthLabel(LocalDate d) {
        return d.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " " + d.getYear();
    }

    /**
     * FIX: backlog 1.6. See generateInvoice()'s own call-site comment.
     */
    private void postInvoiceRevenueJournal(TenantId tenantId, BookAgencyInvoice invoice,
                                           BigDecimal subtotal, BigDecimal vatAmount) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookingagency:invoice")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                log.warn("Chart of Accounts missing account {} or {} for tenant={} — invoice={} revenue not posted",
                        AR_ACCOUNT_CODE, REVENUE_ACCOUNT_CODE, tenantId, invoice.getId());
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("bookingagency", "invoice-issued", invoice.getId()),
                        "Booking agency invoice " + invoice.getInvoiceNumber(),
                        "The chart of accounts has no account " + AR_ACCOUNT_CODE + " (debtors) or " + REVENUE_ACCOUNT_CODE + " (revenue).");
                return;
            }

            boolean hasVat = vatAmount != null && vatAmount.compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = null;
            if (hasVat) {
                vatAccountId = findAccountByCode(tenantId, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    log.warn("Chart of Accounts missing VAT Output ({}) for tenant={} — invoice={} revenue not posted",
                            VAT_ACCOUNT_CODE, tenantId, invoice.getId());
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("bookingagency", "invoice-issued", invoice.getId()),
                            "Booking agency invoice " + invoice.getInvoiceNumber(),
                            "The chart of accounts has no VAT output account " + VAT_ACCOUNT_CODE + ".");
                    return;
                }
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Booking agency invoice — " + invoice.getInvoiceNumber(),
                    invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Retainer revenue — " + invoice.getInvoiceNumber(),
                    null, subtotal));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, vatAmount));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    invoice.getInvoiceDate(), "Booking agency invoice: " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("bookingagency", "invoice-issued", invoice.getId()), req);
            log.info("Posted revenue journal for booking agency invoice={} tenant={}",
                    invoice.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            log.error("Failed to post revenue journal for invoice={} tenant={}: {}",
                    invoice.getId(), tenantId, e.getMessage(), e);
        }
    }

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private BookAgencyInvoice lockInvoice(TenantId tenantId, UUID invoiceId) {
        return invoiceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", invoiceId.toString()));
    }

    @Transactional
    public BookAgencyInvoiceResponse sendInvoice(TenantId tenantId, UUID invoiceId) {
        BookAgencyInvoice invoice = lockInvoice(tenantId, invoiceId);
        BookAgencyClient client = clientRepo.findActiveById(tenantId.getValue(), invoice.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyClient", invoice.getClientId().toString()));
        if (!InvoiceRules.DRAFT.equals(invoice.getStatus())) {
            throw new HandyFlowException("Only a draft invoice can be sent. This one is " + invoice.getStatus().toLowerCase() + ".",
                    HttpStatus.UNPROCESSABLE_ENTITY, "INVOICE_NOT_DRAFT");
        }

        invoice.markSent();
        invoiceRepo.save(invoice);

        // The PDF is made after the invoice is marked sent, so it shows the sent invoice. If it cannot be made, the email still goes, without it.
        byte[] pdf = null;
        try { pdf = documents.invoicePdf(tenantId, invoice.getId()); }
        catch (RuntimeException e) { log.error("Could not make the PDF for invoice {}: {}", invoice.getInvoiceNumber(), e.getMessage(), e); }
        agencyMailer.invoice(client, invoice, documents.identity(tenantId), pdf);
        return toInvoiceResponse(invoice);
    }

    @Transactional
    public BookAgencyInvoiceResponse recordPayment(TenantId tenantId, UUID invoiceId,
                                                   RecordBookAgencyPaymentRequest req, UUID userId, String userName) {
        // The invoice row is locked, so two clicks at once cannot both pass the balance check.
        BookAgencyInvoice invoice = lockInvoice(tenantId, invoiceId);
        LocalDate today = LocalDate.now(SA);

        String problem = InvoiceRules.paymentProblem(invoice.getStatus(), invoice.getTotal().subtract(invoice.netCredit()), invoice.getAmountPaid(),
                req.amount(), req.paidDate(), today);
        if (problem != null) {
            throw new HandyFlowException(InvoiceRules.message(problem, invoice.balance()), HttpStatus.UNPROCESSABLE_ENTITY, problem);
        }

        BookAgencyPayment payment = BookAgencyPayment.create(tenantId.getValue(), invoiceId, req.amount(),
                req.paidDate(), req.method(), req.reference(), req.bankAccountId(), userId, userName);
        paymentRepo.save(payment);

        invoice.recordPayment(req.amount(), today);
        invoiceRepo.save(invoice);

        postPaymentJournal(tenantId, invoice, payment);

        log.info("Recorded payment={} against booking agency invoice={} newStatus={}",
                req.amount(), invoice.getInvoiceNumber(), invoice.getStatus());
        return toInvoiceResponse(invoice);
    }

    /**
     * Posts the money received to the ledger on the date it was received. The posting key is the saved payment's id, so the
     * same payment can never be posted twice, whatever happens to the request. A payment that cannot be posted (no bank
     * account chosen, no debtors account) is queued in Accounting's posting-problems list instead of being lost in a log.
     */
    private void postPaymentJournal(TenantId tenantId, BookAgencyInvoice invoice, BookAgencyPayment payment) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookingagency:payment")) return;
        String key = PostingKeys.of("bookingagency", "payment-received", payment.getId());
        String summary = "Payment on booking agency invoice " + invoice.getInvoiceNumber();
        try {
            if (payment.getBankAccountId() == null) {
                accountingFacade.recordPostingFailure(tenantId, key, summary,
                        "No bank account was chosen, so the ledger does not know where the money went.");
                return;
            }
            Optional<UUID> bankGl = accountingFacade.resolveBankAccountGL(tenantId, payment.getBankAccountId());
            if (bankGl.isEmpty()) {
                accountingFacade.recordPostingFailure(tenantId, key, summary, "The chosen bank account is not linked to a ledger account.");
                return;
            }
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            if (arAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, key, summary, "The chart of accounts has no account " + AR_ACCOUNT_CODE + " (debtors).");
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                    new CreateJournalEntryRequest.JournalLineRequest(bankGl.get(), "Payment received — " + invoice.getInvoiceNumber(), payment.getAmount(), null),
                    new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Payment received — " + invoice.getInvoiceNumber(), null, payment.getAmount()));
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(payment.getPaidDate(),
                    "Payment received: " + invoice.getInvoiceNumber(), invoice.getInvoiceNumber(), "PAYMENT", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
        } catch (Exception e) {
            log.error("Failed to post payment journal for invoice={} tenant={}: {}", invoice.getId(), tenantId, e.getMessage(), e);
        }
    }

    /**
     * Voids an invoice that has received no money: it stays on record (numbers are never reused) but no longer counts as owed,
     * and the revenue it posted is reversed in the ledger. An invoice that has been paid cannot be voided.
     */
    @Transactional
    public BookAgencyInvoiceResponse voidInvoice(TenantId tenantId, UUID invoiceId, String reason) {
        BookAgencyInvoice invoice = lockInvoice(tenantId, invoiceId);
        String problem = InvoiceRules.voidProblem(invoice.getStatus(), invoice.getAmountPaid(), invoice.getCreditedAmount().add(invoice.getCreditMoved().abs()));
        if (problem != null) {
            throw new HandyFlowException(InvoiceRules.message(problem, invoice.balance()), HttpStatus.UNPROCESSABLE_ENTITY, problem);
        }
        invoice.voidInvoice(reason == null || reason.isBlank() ? null : reason.trim());
        invoiceRepo.save(invoice);
        postVoidJournal(tenantId, invoice);
        log.info("Voided booking agency invoice={} tenant={}", invoice.getInvoiceNumber(), tenantId);
        return toInvoiceResponse(invoice);
    }

    /** The opposite of the revenue journal, dated today (the day it was voided). */
    private void postVoidJournal(TenantId tenantId, BookAgencyInvoice invoice) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookingagency:invoice")) return;
        String key = PostingKeys.of("bookingagency", "invoice-voided", invoice.getId());
        String summary = "Void of booking agency invoice " + invoice.getInvoiceNumber();
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            boolean hasVat = invoice.getVatAmount() != null && invoice.getVatAmount().signum() > 0;
            UUID vatAccountId = hasVat ? findAccountByCode(tenantId, VAT_ACCOUNT_CODE) : null;
            if (arAccountId == null || revenueAccountId == null || (hasVat && vatAccountId == null)) {
                accountingFacade.recordPostingFailure(tenantId, key, summary, "The chart of accounts is missing the debtors, revenue or VAT output account.");
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "Void — " + invoice.getInvoiceNumber(), invoice.getSubtotal(), null));
            if (hasVat) lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "Void VAT — " + invoice.getInvoiceNumber(), invoice.getVatAmount(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Void — " + invoice.getInvoiceNumber(), null, invoice.getTotal()));
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(LocalDate.now(SA),
                    "Void booking agency invoice: " + invoice.getInvoiceNumber(), invoice.getInvoiceNumber(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
        } catch (Exception e) {
            log.error("Failed to post void journal for invoice={} tenant={}: {}", invoice.getId(), tenantId, e.getMessage(), e);
        }
    }

    /**
     * Credits part or all of what an invoice still owes. The invoice row is locked, so two credits at once cannot both pass the check.
     * The credit note gets its own number (BAC), the ledger gets the opposite of the revenue that was posted (dated today, once per credit note),
     * and the invoice's balance and status move. Amounts are VAT included; the VAT is split in the invoice's proportion.
     */
    @Transactional
    public CreditNoteResponse createCreditNote(TenantId tenantId, UUID invoiceId, CreateCreditNoteRequest req, UUID userId, String userName) {
        BookAgencyInvoice invoice = lockInvoice(tenantId, invoiceId);
        String problem = CreditRules.problem(invoice.getStatus(), invoice.getTotal().subtract(invoice.getCreditedAmount()), req.amount(), req.reason());
        if (problem != null) {
            throw new HandyFlowException(CreditRules.message(problem, invoice.getTotal().subtract(invoice.getCreditedAmount())), HttpStatus.UNPROCESSABLE_ENTITY, problem);
        }
        List<BookAgencyCreditNote> before = creditRepo.findByInvoice(invoiceId);
        BigDecimal vatBefore = before.stream().map(BookAgencyCreditNote::getVatAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        CreditRules.Split split = CreditRules.split(invoice.getTotal(), invoice.getVatAmount(), invoice.getCreditedAmount(), vatBefore, req.amount());
        LocalDate today = LocalDate.now(SA);
        String number = "BAC" + String.format("%05d", sequenceService.nextValue(tenantId, "BOOKINGAGENCY_CREDIT"));

        BookAgencyCreditNote note = BookAgencyCreditNote.create(tenantId.getValue(), invoice, number, today, req.reason(), split, req.amount(), userId, userName);
        creditRepo.save(note);
        invoice.applyCredit(req.amount(), today);
        invoiceRepo.save(invoice);
        postCreditJournal(tenantId, invoice, note);
        log.info("Credit note {} of {} on booking agency invoice={} newStatus={}", number, req.amount(), invoice.getInvoiceNumber(), invoice.getStatus());
        return toCreditResponse(note);
    }

    @Transactional(readOnly = true)
    public List<CreditNoteResponse> getCreditNotes(TenantId tenantId, UUID invoiceId) {
        invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", invoiceId.toString()));
        return creditRepo.findByInvoice(invoiceId).stream().map(this::toCreditResponse).toList();
    }

    /** Emails one credit note, as a PDF, to the client's contact. Returns the address it went to. */
    @Transactional(readOnly = true)
    public String emailCreditNote(TenantId tenantId, UUID creditNoteId) {
        BookAgencyCreditNote note = creditRepo.findByTenantAndId(tenantId.getValue(), creditNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyCreditNote", creditNoteId.toString()));
        BookAgencyClient client = findActiveClient(tenantId, note.getClientId());
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) {
            throw new HandyFlowException("This client has no contact email. Add one to the client first.", HttpStatus.BAD_REQUEST, "NO_CONTACT_EMAIL");
        }
        BookAgencyInvoice invoice = invoiceRepo.findByTenantAndId(tenantId.getValue(), note.getInvoiceId())
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", note.getInvoiceId().toString()));
        agencyMailer.creditNote(client, note, invoice.getInvoiceNumber(), documents.identity(tenantId), documents.creditNotePdf(tenantId, creditNoteId));
        accessLog.did(tenantId, note.getClientId(), null, AccessLogService.CREDIT_NOTE_EMAILED, note.getCreditNumber());
        return client.getContactEmail();
    }

    /** Credit sitting on the client's account: what the client has paid or been credited beyond what their invoices came to. */
    @Transactional(readOnly = true)
    public CreditOnAccountResponse creditOnAccount(TenantId tenantId, UUID clientId) {
        findActiveClient(tenantId, clientId);
        BigDecimal total = invoiceRepo.findHoldingCredit(clientId).stream()
                .map(i -> CreditMoveRules.creditHeld(i.getStatus(), i.balance())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CreditOnAccountResponse(clientId, total);
    }

    public record CreditOnAccountResponse(UUID clientId, BigDecimal available) {}

    /**
     * Uses credit on the client's account against an invoice that is still owed. The invoice and the invoices holding the credit are locked
     * (in id order, so two requests cannot deadlock); the credit is taken oldest first. Nothing is posted to the ledger: the credit note that
     * created the credit already did that. Each move is written down and access-logged.
     */
    @Transactional
    public BookAgencyInvoiceResponse applyCredit(TenantId tenantId, UUID invoiceId, ApplyCreditRequest req, UUID userId, String userName) {
        BookAgencyInvoice first = invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", invoiceId.toString()));
        UUID clientId = first.getClientId();
        List<UUID> ids = new ArrayList<>();
        ids.add(invoiceId);
        invoiceRepo.findHoldingCredit(clientId).forEach(i -> { if (!ids.contains(i.getId())) ids.add(i.getId()); });
        ids.sort(java.util.Comparator.naturalOrder());
        java.util.Map<UUID, BookAgencyInvoice> locked = new java.util.LinkedHashMap<>();
        for (UUID id : ids) locked.put(id, lockInvoice(tenantId, id));

        BookAgencyInvoice target = locked.get(invoiceId);
        // Oldest first, the same order the holders were listed in, now judged on the locked rows.
        List<CreditMoveRules.Source> sources = new ArrayList<>();
        for (BookAgencyInvoice h : invoiceRepo.findHoldingCredit(clientId)) {
            BookAgencyInvoice row = locked.get(h.getId());
            if (row != null && !row.getId().equals(invoiceId)) sources.add(new CreditMoveRules.Source(row.getId(), CreditMoveRules.creditHeld(row.getStatus(), row.balance())));
        }
        BigDecimal available = sources.stream().map(CreditMoveRules.Source::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        String problem = CreditMoveRules.problem(target.getStatus(), target.balance(), available, req.amount());
        if (problem != null) {
            throw new HandyFlowException(CreditMoveRules.message(problem, target.balance(), available), HttpStatus.UNPROCESSABLE_ENTITY, problem);
        }
        LocalDate today = LocalDate.now(SA);
        for (CreditMoveRules.Part part : CreditMoveRules.allocate(sources, req.amount())) {
            BookAgencyInvoice from = locked.get(part.invoiceId());
            from.moveCredit(part.amount().negate(), today);
            invoiceRepo.save(from);
            jdbc.update("INSERT INTO booka_credit_moves (id, tenant_id, client_id, from_invoice_id, to_invoice_id, amount, moved_by, moved_by_name) VALUES (?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), tenantId.getValue(), clientId, from.getId(), invoiceId, part.amount(), userId, userName);
        }
        target.moveCredit(req.amount(), today);
        invoiceRepo.save(target);
        accessLog.did(tenantId, clientId, null, AccessLogService.CREDIT_APPLIED, target.getInvoiceNumber() + " R " + req.amount().toPlainString());
        log.info("Used credit on account R{} against booking agency invoice={} newStatus={}", req.amount(), target.getInvoiceNumber(), target.getStatus());
        return toInvoiceResponse(target);
    }

    private CreditNoteResponse toCreditResponse(BookAgencyCreditNote c) {
        return new CreditNoteResponse(c.getId(), c.getInvoiceId(), c.getCreditNumber(), c.getIssueDate(), c.getReason(),
                c.getSubtotal(), c.getVatAmount(), c.getTotal(), c.getCreatedByName(), c.getCreatedAt());
    }

    /** Reverses the revenue for the credited part. Posted once per credit note; a failure is queued in Accounting, never lost in a log. */
    private void postCreditJournal(TenantId tenantId, BookAgencyInvoice invoice, BookAgencyCreditNote note) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookingagency:invoice")) return;
        String key = PostingKeys.of("bookingagency", "credit-note", note.getId());
        String summary = "Credit note " + note.getCreditNumber() + " on booking agency invoice " + invoice.getInvoiceNumber();
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            boolean hasVat = note.getVatAmount().signum() > 0;
            UUID vatAccountId = hasVat ? findAccountByCode(tenantId, VAT_ACCOUNT_CODE) : null;
            if (arAccountId == null || revenueAccountId == null || (hasVat && vatAccountId == null)) {
                accountingFacade.recordPostingFailure(tenantId, key, summary, "The chart of accounts is missing the debtors, revenue or VAT output account.");
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            if (note.getSubtotal().signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "Credit — " + note.getCreditNumber(), note.getSubtotal(), null));
            if (hasVat) lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "Credit VAT — " + note.getCreditNumber(), note.getVatAmount(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Credit — " + note.getCreditNumber(), null, note.getTotal()));
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(note.getIssueDate(),
                    "Credit note " + note.getCreditNumber() + " on invoice " + invoice.getInvoiceNumber(), note.getCreditNumber(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
        } catch (Exception e) {
            log.error("Failed to post credit journal for credit note={} tenant={}: {}", note.getId(), tenantId, e.getMessage(), e);
        }
    }

    /**
     * Emails the client's statement (as a PDF) to the client's contact, in the agency's name. Refuses when there is no contact email or
     * nothing is owed. Returns the address it was sent to.
     */
    @Transactional(readOnly = true)
    public String emailStatement(TenantId tenantId, UUID clientId) {
        BookAgencyClient client = findActiveClient(tenantId, clientId);
        if (client.getContactEmail() == null || client.getContactEmail().isBlank()) {
            throw new HandyFlowException("This client has no contact email. Add one to the client first.", HttpStatus.BAD_REQUEST, "NO_CONTACT_EMAIL");
        }
        ClientStatementResponse st = getStatement(tenantId, clientId, null);
        if (st.lines().isEmpty() || st.totalOutstanding().signum() <= 0) {
            throw new HandyFlowException("Nothing is owed, so there is no statement to send.", HttpStatus.BAD_REQUEST, "NOTHING_OWED");
        }
        long overdue = st.lines().stream().filter(l -> l.daysOverdue() > 0).count();
        byte[] pdf = documents.statementPdf(tenantId, clientId, null);
        agencyMailer.statement(client, documents.identity(tenantId), st.totalOutstanding(), st.asOf(), overdue, pdf);
        return client.getContactEmail();
    }

    /** What goes on a statement: invoices still owed, then invoices holding credit on account (shown as a negative balance). */
    private List<BookAgencyInvoice> statementInvoices(UUID clientId) {
        List<BookAgencyInvoice> all = new ArrayList<>(invoiceRepo.findOpenByClient(clientId));
        all.addAll(invoiceRepo.findHoldingCredit(clientId));
        return all;
    }

    /** What a client owes today: every sent invoice with a balance, with how late it is, and totals by age. */
    @Transactional(readOnly = true)
    public ClientStatementResponse getStatement(TenantId tenantId, UUID clientId, LocalDate asOf) {
        BookAgencyClient client = clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyClient", clientId.toString()));
        LocalDate today = asOf != null ? asOf : LocalDate.now(SA);
        List<ClientStatementResponse.Line> lines = new ArrayList<>();
        java.util.Map<String, BigDecimal> buckets = new java.util.LinkedHashMap<>();
        for (String b : List.of("CURRENT", "D1_30", "D31_60", "D61_90", "D90_PLUS")) buckets.put(b, BigDecimal.ZERO);
        BigDecimal total = BigDecimal.ZERO;
        for (BookAgencyInvoice inv : statementInvoices(clientId)) {
            BigDecimal balance = inv.balance();
            String bucket = InvoiceRules.bucket(inv.getDueDate(), today);
            lines.add(new ClientStatementResponse.Line(inv.getId(), inv.getInvoiceNumber(), inv.getInvoiceDate(), inv.getDueDate(),
                    inv.getTotal(), inv.getAmountPaid().add(inv.netCredit()), balance, Math.max(0, InvoiceRules.daysOverdue(inv.getDueDate(), today)), bucket));
            buckets.merge(bucket, balance, BigDecimal::add);
            total = total.add(balance);
        }
        return new ClientStatementResponse(client.getId(), client.getTradingName(), today, lines, buckets, total);
    }

    @Transactional(readOnly = true)
    public Page<BookAgencyInvoiceResponse> getInvoices(TenantId tenantId, UUID clientId, Pageable pageable) {
        findActiveClient(tenantId, clientId);
        return invoiceRepo.findByClient(clientId, pageable).map(this::toInvoiceResponse);
    }

    // ── GL helper ─────────────────────────────────────────────────────────────

    private UUID findAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst()
                .orElse(null);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private BookAgencyResource findResource(TenantId tenantId, UUID id) {
        return resourceRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Resource", id.toString()));
    }

    private BookAgencyOffering findOffering(TenantId tenantId, UUID id) {
        return offeringRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Offering", id.toString()));
    }

    private BookAgencyBooking findBooking(TenantId tenantId, UUID id) {
        return bookingRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Booking", id.toString()));
    }

    private BookAgencyClient findActiveClient(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyClient", id.toString()));
    }

    private BookAgencyProfileResponse toProfileResponse(BookAgencyProfile p) {
        return new BookAgencyProfileResponse(p.getId(), p.getAgencyName(), p.getRegistrationNumber(),
                p.getEmail(), p.getPhone(), p.getPhysicalAddress(), p.getLogoUrl(),
                p.getVatNumber(), p.getBankName(), p.getBankAccountHolder(), p.getBankAccountNumber(), p.getBankBranchCode(), p.getInvoiceTerms());
    }

    private BookAgencyClientResponse toClientResponse(BookAgencyClient c) {
        return new BookAgencyClientResponse(c.getId(), c.getTradingName(), c.getBusinessType(),
                c.getTimezone(), c.getContactName(), c.getContactEmail(), c.getContactPhone(), c.getAnsweringNumber(),
                c.getOnboardedAt(), c.getStatus(), c.getNotes(), c.getCreatedAt(), c.getMonthlyRetainerAmount(), c.getIncludedBookings(), c.getExtraBookingFee(), c.getIncludedInteractions(), c.getInteractionFee(), c.getMinuteFee(), c.isCustomerReminders(), c.isCustomerSelfService(), c.isRequiresApproval());
    }

    private PortalAccessGrantResponse toGrantResponse(BookPortalAccessGrant g) {
        String state = PortalInviteRules.state(g.getStatus(), g.getInviteTokenExpiresAt(), java.time.Instant.now());
        return new PortalAccessGrantResponse(g.getId(), g.getInviteEmail(), g.getStatus(),
                g.getInvitedAt(), g.getAcceptedAt(), g.getRevokedAt(),
                state, "PENDING".equals(g.getStatus()) ? g.getInviteTokenExpiresAt() : null, PortalInviteRules.canResend(state));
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
                b.getBufferMinutes(), b.getCancelReason(), b.getCreatedBy(), b.getRescheduledCount(),
                b.getChangeRequestType(), b.getChangeRequestNote(), b.getChangeRequestedAt());
    }

    private BookAgencyInvoiceResponse toInvoiceResponse(BookAgencyInvoice inv) {
        return new BookAgencyInvoiceResponse(inv.getId(), inv.getInvoiceNumber(), inv.getDescription(),
                inv.getPeriodStart(), inv.getPeriodEnd(), inv.getInvoiceDate(), inv.getDueDate(),
                inv.getSubtotal(), inv.getVatAmount(), inv.getTotal(), inv.getAmountPaid(), inv.netCredit(), inv.balance(),
                inv.getStatus(), inv.getSentAt(), inv.getPaidAt(), inv.getVoidReason(),
                inv.getTotal().subtract(inv.getCreditedAmount()), inv.getVatType(), inv.getVatRate(), inv.getVatReason());
    }
}