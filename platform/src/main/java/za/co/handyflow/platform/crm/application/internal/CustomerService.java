package za.co.handyflow.platform.crm.application.internal;

import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.crm.domain.model.*;
import za.co.handyflow.platform.crm.domain.repository.CustomerActivityRepository;
import za.co.handyflow.platform.crm.domain.repository.CustomerRepository;
import za.co.handyflow.platform.crm.dto.*;
import za.co.handyflow.platform.shared.ConflictException;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.UserRecipientResolver;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CustomerService — application-layer orchestrator for the CRM module.
 *
 * ═══════════════════════════════════════════════════════════════════════
 * ARCHITECTURE NOTES (for junior devs):
 *
 * WHERE does business logic live?
 * ┌──────────────────┬────────────────────────────────────────────────┐
 * │ CustomerService  │ Orchestration: fetch, validate, save, map      │
 * │ Customer (entity)│ Domain rules: what is valid state, how state   │
 * │                  │ transitions happen, what gets recorded         │
 * └──────────────────┴────────────────────────────────────────────────┘
 *
 * The service should NOT contain business rules like:
 *   "a deleted customer can't be deleted again"
 *   "email must be normalised to lowercase"
 * Those live in the Customer entity (domain model).
 *
 * The service SHOULD contain:
 *   "does another customer with this email already exist?"
 *   "which page of results did we ask for?"
 *   "map domain object to DTO for the response"
 *
 * SECURITY CONTEXT:
 * Every mutation now resolves the acting user from Spring Security.
 * The original code passed `null` to softDelete() — that loses the
 * audit trail.  `currentUserId()` is a helper that safely extracts
 * the UUID from whatever authentication principal your app uses.
 * ═══════════════════════════════════════════════════════════════════════
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository            customerRepository;
    private final CustomerActivityRepository    activityRepository;
    private final CustomerNameSimilarityChecker similarityChecker;
    private final EmailService                  emailService;
    private final TenantAdminRecipients         tenantAdminRecipients;
    private final NotificationService           notificationService;
    private final UserRecipientResolver         userRecipientResolver;
    private final CustomFieldService            customFieldService;
    private final LeadRoutingService            routingService;
    private final WorkflowService               workflowService;
    private final CrmAuditService               audit;
    private final za.co.handyflow.platform.crm.domain.repository.CustomerDuplicateDismissalRepository dismissalRepository;
    private final WebhookService                webhookService;

    // ══════════════════════════════════════════════════════════════════════
    // READ operations
    // ══════════════════════════════════════════════════════════════════════

    /** Most ids "select everything that matches" will return. */
    public static final int MATCHING_IDS_MAX = 2000;

    /** The ids the list would show for this search and filters, name order, up to {@link #MATCHING_IDS_MAX}. Reads the list's own query, page by page. */
    @Transactional(readOnly = true)
    public za.co.handyflow.platform.crm.dto.MatchingIdsResponse matchingIds(TenantId tenantId, String search, Boolean mine, CustomerFilter f) {
        var ids = new java.util.ArrayList<UUID>();
        long total = 0;
        for (int page = 0; ids.size() < MATCHING_IDS_MAX; page++) {
            var p = getCustomers(tenantId, search, mine, f, PageRequest.of(page, 500, org.springframework.data.domain.Sort.by("name")));
            total = p.getTotalElements();
            for (var c : p.getContent()) { if (ids.size() < MATCHING_IDS_MAX) ids.add(c.id()); }
            if (!p.hasNext()) break;
        }
        return new za.co.handyflow.platform.crm.dto.MatchingIdsResponse(ids, total, total > ids.size());
    }

    /** The list with narrowing choices (type, status, owner, source, tag). With none, it is the plain list above. */
    @Transactional(readOnly = true)
    public Page<CustomerResponse> getCustomers(TenantId tenantId, String search, Boolean mine, CustomerFilter f, Pageable pageable) {
        if (f == null || f.isEmpty()) return getCustomers(tenantId, search, mine, pageable);
        UUID owner = Boolean.TRUE.equals(mine) ? currentUserId() : null;
        return CustomerFilterQuery.page(customerRepository, tenantId, f, search, owner, CustomerSortRules.sanitise(pageable)).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<CustomerResponse> getCustomers(TenantId tenantId, String search,
                                               Boolean mine, Pageable pageable) {
        // FIX: backlog 4.1 — "my leads" filter. Deliberately takes priority
        // over search when both are somehow set (the controller only ever
        // sends one or the other in practice, but this keeps the method's
        // own behaviour unambiguous rather than silently picking one).
        if (Boolean.TRUE.equals(mine)) {
            return customerRepository
                    .findAllActiveForOwnerOrUnassigned(tenantId, currentUserId(), pageable)
                    .map(this::toResponse);
        }
        String prefix = CustomerSearchTerms.prefixQuery(search);
        var page = prefix == null
                ? customerRepository.findAllActiveSorted(tenantId, CustomerSortRules.sanitise(pageable))
                // searchActive sorts by relevance itself; the page's own sort must not be added
                : customerRepository.searchActive(tenantId, prefix, search.strip(),
                        PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return page.map(this::toResponse);
    }

    /** The board shows every open lead up to this many (newest first), and the latest closed ones from the last 90 days. */
    public static final int PIPELINE_OPEN_LIMIT = 1000;
    public static final int PIPELINE_CLOSED_LIMIT = 200;
    public static final int PIPELINE_CLOSED_DAYS = 90;

    /** The pipeline board: open leads (newest first, capped) plus recently closed ones. */
    @Transactional(readOnly = true)
    public List<CustomerResponse> getPipeline(TenantId tenantId) {
        Instant since = Instant.now().minus(PIPELINE_CLOSED_DAYS, java.time.temporal.ChronoUnit.DAYS);
        var rows = new java.util.ArrayList<Customer>(customerRepository.findOpenLeads(tenantId, org.springframework.data.domain.PageRequest.of(0, PIPELINE_OPEN_LIMIT)));
        for (var closed : new za.co.handyflow.platform.crm.domain.model.LeadStage[]{
                za.co.handyflow.platform.crm.domain.model.LeadStage.WON, za.co.handyflow.platform.crm.domain.model.LeadStage.LOST}) {
            rows.addAll(customerRepository.findClosedLeads(tenantId, closed, since, org.springframework.data.domain.PageRequest.of(0, PIPELINE_CLOSED_LIMIT)));
        }
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public CustomerResponse getCustomer(TenantId tenantId, UUID id) {
        return customerRepository.findActiveById(tenantId, id)
                .map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", id.toString()));
    }

    /**
     * Returns soft-deleted customers for the "Deleted Customers" view.
     * WHY expose this? Accidental deletes happen.  Staff need a way to
     * see and restore them without opening a support ticket.
     */
    @Transactional(readOnly = true)
    public Page<CustomerResponse> getDeletedCustomers(TenantId tenantId, Pageable pageable) {
        return customerRepository.findAllDeleted(tenantId, pageable)
                .map(this::toResponse);
    }

    /**
     * Activity timeline — paginated, newest first.
     * WHY paginated?  Active customers accumulate hundreds of events.
     * Returning all of them in one shot would be slow and expensive.
     */
    @Transactional(readOnly = true)
    public Page<CustomerActivityResponse> getActivities(TenantId tenantId,
                                                        UUID customerId,
                                                        Pageable pageable) {
        // Verify the customer belongs to this tenant first
        if (!customerRepository.existsActiveById(tenantId, customerId)) {
            throw new ResourceNotFoundException("Customer", customerId.toString());
        }
        return activityRepository.findByCustomer(tenantId, customerId, pageable)
                .map(this::toActivityResponse);
    }

    /**
     * FIX: "no lead/pipeline stage tracking" gap. Separate small endpoint/DTO
     * rather than folding into CustomerResponse.
     */
    @Transactional(readOnly = true)
    public StageResponse getStage(TenantId tenantId, UUID id) {
        var customer = requireActive(tenantId, id);
        return toStageResponse(customer);
    }

    // ══════════════════════════════════════════════════════════════════════
    // WRITE operations
    // ══════════════════════════════════════════════════════════════════════

    /** What to do when the new name looks like an existing customer. */
    private enum DuplicateMode { REFUSE, ALLOW, ALLOW_AND_FLAG }

    @Transactional
    public CustomerResponse createCustomer(TenantId tenantId, CreateCustomerRequest request) {
        return create(tenantId, request, DuplicateMode.REFUSE);
    }

    /** The "Create anyway" path: the person has seen the similar-name warning and says this is a different customer. */
    @Transactional
    public CustomerResponse createCustomer(TenantId tenantId, CreateCustomerRequest request, boolean confirmNotDuplicate) {
        return create(tenantId, request, confirmNotDuplicate ? DuplicateMode.ALLOW : DuplicateMode.REFUSE);
    }

    /** A web enquiry: never refused for a similar name (the enquiry would be lost); the new lead is flagged for review instead. */
    @Transactional
    public CustomerResponse createFromCapture(TenantId tenantId, CreateCustomerRequest request) {
        return create(tenantId, request, DuplicateMode.ALLOW_AND_FLAG);
    }

    /**
     * Adds a web enquiry to the customer who already has this email, so it is not thrown away, and tells the owner
     * (or the tenant admins). Returns false when nobody has that email.
     */
    @Transactional
    public boolean attachEnquiry(TenantId tenantId, String email, String capturedDetails) {
        if (email == null || email.isBlank()) return false;
        var found = customerRepository.findActiveByEmail(tenantId, email.strip().toLowerCase());
        if (found.isEmpty()) return false;
        var customer = found.get();
        customer.addNote(DuplicateRules.enquiryNote(capturedDetails), currentUserId());
        customerRepository.save(customer);
        notifyEnquiry(tenantId, customer);
        return true;
    }

    private CustomerResponse create(TenantId tenantId, CreateCustomerRequest request, DuplicateMode mode) {
        // Guard 1: exact email uniqueness (hard constraint, 409 on match).
        // The DB partial unique index (V8) is the hard backstop against race conditions.
        if (request.email() != null && !request.email().isBlank()) {
            String normalised = request.email().strip().toLowerCase();
            if (customerRepository.existsActiveByEmail(tenantId, normalised)) {
                throw new ConflictException(
                        "A customer with email '" + request.email() + "' already exists"
                );
            }
        }

        // Guard 2: a name that looks very similar is a warning the person can override with "Create anyway"
        // (a branch, or a person and his company, is a different customer). A web enquiry is never refused.
        String similarTo = null;
        if (request.name() != null && !request.name().isBlank()) {
            var existingNames = customerRepository.findAllActiveNames(tenantId);
            similarTo = similarityChecker.findProbableDuplicate(request.name(), existingNames).orElse(null);
            if (similarTo != null && mode == DuplicateMode.REFUSE) {
                throw new ConflictException(DuplicateRules.similarMessage(similarTo, request.name()));
            }
        }

        var customer = Customer.create(
                tenantId,
                request.name(),
                request.email(),
                request.phone(),
                addressToMap(request.address()),
                request.taxNumber(),
                request.notes(),
                request.customerType(),
                currentUserId()
        ).withInitialSource(request.leadSource())
                .withInitialCustomValues(customFieldService.clean(tenantId, request.customFields(), null));

        // Apply initial tags if provided
        if (request.tags() != null) {
            request.tags().forEach(tag -> customer.addTag(tag, currentUserId()));
        }

        if (similarTo != null && mode == DuplicateMode.ALLOW_AND_FLAG) {
            customer.addNote(DuplicateRules.possibleDuplicateNote(similarTo), currentUserId());
        }
        customerRepository.save(customer);
        log.info("[CRM] Customer created id={} name='{}' tenant={} by={}",
                customer.getId(), customer.getName(), tenantId, currentUserId());

        // FIX: backlog 4.1 — this used to say "Customer has no
        // assignment/ownership field at all... inventing one would be
        // scope creep" — that's no longer true; ownership shipped in 4.1.
        // notifyNewLead() now routes to the owner first (see its own
        // Javadoc), tenant admins only as a fallback.
        if (customer.getCustomerType() == CustomerType.LEAD) {
            routingService.routeNewLead(tenantId, customer);   // only acts when nobody owns the lead (import, web form)
            notifyNewLead(tenantId, customer);
            workflowService.fire(tenantId, za.co.handyflow.platform.crm.domain.model.WorkflowTrigger.LEAD_CREATED, customer, null);
            webhookService.publish(tenantId, za.co.handyflow.platform.crm.domain.model.WebhookEvent.LEAD_CREATED, customer);
        }

        return toResponse(customer);
    }

    @Transactional
    public CustomerResponse updateCustomer(TenantId tenantId, UUID id,
                                           UpdateCustomerRequest request) {
        var customer = requireActive(tenantId, id);
        var actingUser = currentUserId();

        // Email uniqueness: only check if email is actually changing
        if (request.email() != null && !request.email().isBlank()) {
            var normalised = request.email().strip().toLowerCase();
            if (!normalised.equals(customer.getEmail())) {
                if (customerRepository.existsActiveByEmailExcluding(tenantId, normalised, id)) {
                    throw new ConflictException(
                            "A customer with email '" + request.email() + "' already exists"
                    );
                }
            }
        }

        String typeProblem = CustomerUpdateRules.typeChangeProblem(
                customer.getCustomerType().name(), request.customerType() == null ? null : request.customerType().name());
        if (typeProblem != null) throw new IllegalArgumentException(typeProblem);

        customer.update(
                request.name(),
                request.email(),
                request.phone(),
                addressToMap(request.address()),
                request.taxNumber(),
                request.notes(),
                actingUser
        );
        customer.changeSource(request.leadSource(), actingUser);
        if (request.customFields() != null) {
            customer.changeCustomValues(customFieldService.clean(tenantId, request.customFields(), customer.getCustomValues()), actingUser);
        }

        // Status change via update (staff can set ACTIVE/INACTIVE/BLOCKED)
        if (request.status() != null && request.status() != customer.getStatus()) {
            customer.changeStatus(request.status(), actingUser);
        }

        customerRepository.save(customer);
        log.info("[CRM] Customer updated id={} tenant={} by={}", id, tenantId, actingUser);
        webhookService.publish(tenantId, za.co.handyflow.platform.crm.domain.model.WebhookEvent.CUSTOMER_UPDATED, customer);
        return toResponse(customer);
    }

    /**
     * Soft-delete a customer.
     *
     * WHY check for active bookings and invoices before deleting?
     * The original code deleted silently even if the customer had upcoming
     * bookings or unpaid invoices.  Staff would then find orphaned bookings
     * and invoices with no customer record attached, causing support tickets.
     *
     * We now refuse the delete with a clear, actionable error message.
     * Staff must cancel/complete bookings and settle invoices first.
     *
     * WHY ConflictException (409)?
     * The request is well-formed — valid customer ID, correct permissions.
     * The problem is a BUSINESS CONFLICT: deleting would orphan related
     * records.  409 is the correct HTTP status for this.
     *
     * WHY two separate checks instead of one combined query?
     * Separate checks give separate, actionable messages:
     *   "3 active bookings exist. Cancel them first."
     *   "2 unpaid invoices exist. Settle them first."
     * A combined "has related records" message forces staff to go hunting.
     */
    @Transactional
    public void softDeleteCustomer(TenantId tenantId, UUID id) {
        var customer   = requireActive(tenantId, id);
        var actingUser = currentUserId();

        // Guard 1: active bookings
        long activeBookings = customerRepository.countActiveBookings(tenantId, id);
        if (activeBookings > 0) {
            throw new ConflictException(
                    "Cannot delete '" + customer.getName() + "' — " + activeBookings +
                            " active booking" + (activeBookings == 1 ? "" : "s") +
                            " exist. Cancel or complete them first."
            );
        }

        // Guard 1b: branches
        long branches = customerRepository.countActiveBranches(tenantId, id);
        if (branches > 0) {
            throw new ConflictException(
                    "Cannot delete '" + customer.getName() + "' — " + branches +
                            " branch" + (branches == 1 ? "" : "es") +
                            " sit under it. Move them to another company or make them top-level first."
            );
        }

        // Guard 2: unpaid invoices
        long unpaidInvoices = customerRepository.countUnpaidInvoices(tenantId, id);
        if (unpaidInvoices > 0) {
            throw new ConflictException(
                    "Cannot delete '" + customer.getName() + "' — " + unpaidInvoices +
                            " unpaid invoice" + (unpaidInvoices == 1 ? "" : "s") +
                            " exist. Settle or void them first."
            );
        }

        customer.softDelete(actingUser);
        customerRepository.save(customer);
        log.info("[CRM] Customer soft-deleted id={} tenant={} by={}", id, tenantId, actingUser);
        audit.record(tenantId, AuditEntity.CUSTOMER, id, customer.getName(), AuditAction.DELETED, null);
        webhookService.publish(tenantId, za.co.handyflow.platform.crm.domain.model.WebhookEvent.CUSTOMER_DELETED, customer);
    }

    /**
     * Restore a previously soft-deleted customer.
     *
     * WHY check email uniqueness on restore?
     * While the customer was deleted, another customer might have been
     * created with the same email.  Restoring would then violate the
     * partial unique index and cause a cryptic DB error.
     * We check first and throw a friendly ConflictException instead.
     */
    @Transactional
    public CustomerResponse restoreCustomer(TenantId tenantId, UUID id) {
        var customer = customerRepository.findDeletedById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Deleted customer", id.toString()));
        if (customer.isAnonymised()) {
            throw new ConflictException("This customer was erased under POPIA and cannot be restored.");
        }

        // Check email won't conflict with an active customer
        if (customer.getEmail() != null) {
            if (customerRepository.existsActiveByEmail(tenantId, customer.getEmail())) {
                throw new ConflictException(
                        "Cannot restore: another active customer already uses email '"
                                + customer.getEmail() + "'. Update the email before restoring."
                );
            }
        }

        var actingUser = currentUserId();
        customer.restore(actingUser);
        customerRepository.save(customer);
        log.info("[CRM] Customer restored id={} tenant={} by={}", id, tenantId, actingUser);
        return toResponse(customer);
    }

    /**
     * Add a timestamped, attributed note to a customer's timeline.
     * WHY not just update the notes text field?
     * The timeline note records WHO added it and WHEN.
     * The notes field is an unattributed scratch pad.
     * Both have their place.
     */
    @Transactional
    public CustomerActivityResponse addNote(TenantId tenantId, UUID id, AddNoteRequest request) {
        var customer = requireActive(tenantId, id);
        customer.addNote(request.note(), currentUserId());
        customerRepository.save(customer);
        // The most recent activity is the one we just added
        var latest = customer.getActivities().get(0);
        return toActivityResponse(latest);
    }

    /** The tags this account uses, most used first, so a tag someone typed once is offered to everyone. */
    @Transactional(readOnly = true)
    public java.util.List<java.util.Map<String, Object>> tagUsage(TenantId tenantId) {
        return customerRepository.findTagUsage(tenantId).stream()
                .map(r -> java.util.Map.<String, Object>of("tag", String.valueOf(r[0]), "count", ((Number) r[1]).longValue())).toList();
    }

    @Transactional
    public CustomerResponse addTag(TenantId tenantId, UUID id, String tag) {
        var customer = requireActive(tenantId, id);
        customer.addTag(tag, currentUserId());
        customerRepository.save(customer);
        return toResponse(customer);
    }

    @Transactional
    public CustomerResponse removeTag(TenantId tenantId, UUID id, String tag) {
        var customer = requireActive(tenantId, id);
        customer.removeTag(tag, currentUserId());
        customerRepository.save(customer);
        return toResponse(customer);
    }

    /** Sets the status (active, inactive, blocked) and writes the timeline entry. Nothing happens when it is already that status. */
    @Transactional
    public CustomerResponse changeStatus(TenantId tenantId, UUID id, CustomerStatus status) {
        if (status == null) throw new IllegalArgumentException("Choose a status");
        var customer = requireActive(tenantId, id);
        customer.changeStatus(status, currentUserId());
        customerRepository.save(customer);
        log.info("[CRM] Customer status set id={} tenant={} status={} by={}", id, tenantId, status, currentUserId());
        return toResponse(customer);
    }

    /**
     * FIX: backlog 4.1 — "no lead ownership/assignment" gap. Unlike
     * changeStage(), this is valid for any customer type, not just LEAD —
     * see Customer.assignOwner()'s own Javadoc for why.
     */
    @Transactional
    public CustomerResponse assignOwner(TenantId tenantId, UUID id, UUID newOwnerId) {
        var customer = requireActive(tenantId, id);
        if (newOwnerId != null && userRecipientResolver.resolveUser(tenantId, newOwnerId).isEmpty()) {
            throw new IllegalArgumentException("That person is not a user of this account");
        }
        customer.assignOwner(newOwnerId, currentUserId());
        customerRepository.save(customer);
        log.info("[CRM] Customer owner changed id={} tenant={} newOwner={} by={}",
                id, tenantId, newOwnerId, currentUserId());
        return toResponse(customer);
    }

    /**
     * FIX: backlog 4.2 — "no deal value / expected close date" gap. This
     * service method was missing even though Customer.updateDeal() (the
     * domain method) and the CustomerResponse fields both existed —
     * confirmed on inspection and added now. Mirrors assignOwner()'s shape
     * exactly.
     */
    @Transactional
    public CustomerResponse updateDeal(TenantId tenantId, UUID id,
                                       BigDecimal dealValue, LocalDate expectedCloseDate) {
        var customer = requireActive(tenantId, id);
        customer.updateDeal(dealValue, expectedCloseDate, currentUserId());
        customerRepository.save(customer);
        log.info("[CRM] Customer deal updated id={} tenant={} by={}", id, tenantId, currentUserId());
        return toResponse(customer);
    }

    /** Turns a converted customer back into a lead. Refused while it has active bookings or unpaid invoices. */
    @Transactional
    public CustomerResponse undoConversion(TenantId tenantId, UUID id, String reason) {
        var customer = requireActive(tenantId, id);
        String why = ConversionRules.cleanReason(reason);
        try {
            ConversionRules.checkUndo(customer.getCustomerType(), customerRepository.countActiveBookings(tenantId, id), customerRepository.countUnpaidInvoices(tenantId, id));
        } catch (IllegalStateException e) {
            throw new ConflictException("Cannot undo the conversion of '" + customer.getName() + "': " + e.getMessage());
        }
        customer.undoConversion(currentUserId(), why);
        customerRepository.save(customer);
        log.info("[CRM] Conversion undone id={} tenant={} by={}", id, tenantId, currentUserId());
        audit.record(tenantId, AuditEntity.CUSTOMER, id, customer.getName(), AuditAction.CONVERSION_UNDONE, why);
        return toResponse(customer);
    }

    /** The existing customers this lead looks like. Read only. */
    @Transactional(readOnly = true)
    public za.co.handyflow.platform.crm.dto.ConvertCheckResponse convertCheck(TenantId tenantId, UUID id) {
        var lead = requireActive(tenantId, id);
        return new za.co.handyflow.platform.crm.dto.ConvertCheckResponse(matchesFor(tenantId, lead).stream()
                .map(m -> new za.co.handyflow.platform.crm.dto.ConvertCheckResponse.Match(m.id(), m.name(), m.reasons())).toList());
    }

    private java.util.List<ConvertMatchRules.Match> matchesFor(TenantId tenantId, Customer lead) {
        var rows = customerRepository.findConvertCandidates(tenantId, lead.getId(),
                org.springframework.data.domain.PageRequest.of(0, CustomerDuplicateService.SCAN_LIMIT));
        var candidates = rows.stream().map(r -> new ConvertMatchRules.Candidate((UUID) r[0], (String) r[1], (String) r[2], (String) r[3])).toList();
        var dismissed = new java.util.HashSet<>(dismissalRepository.findPairKeys(tenantId));
        return ConvertMatchRules.find(new ConvertMatchRules.Candidate(lead.getId(), lead.getName(), lead.getPhone(), lead.getTaxNumber()),
                candidates, dismissed, (a, b) -> CustomerNameSimilarityChecker.jaroWinkler(a, b) >= CustomerNameSimilarityChecker.THRESHOLD);
    }

    @Transactional
    public CustomerResponse convertToCustomer(TenantId tenantId, UUID id, String overrideReason) {
        var customer = requireActive(tenantId, id);
        customer.convertToCustomer(currentUserId());
        // Looks like an existing customer: a written reason is needed. A refusal here rolls the whole conversion back.
        var matches = matchesFor(tenantId, customer);
        String reason = ConvertMatchRules.checkOverride(matches, overrideReason);
        customerRepository.save(customer);
        log.info("[CRM] Lead converted to customer id={} tenant={} by={} matched={}", id, tenantId, currentUserId(), reason != null);
        audit.record(tenantId, AuditEntity.CUSTOMER, id, customer.getName(), AuditAction.CONVERTED, ConvertMatchRules.auditText(matches, reason));
        webhookService.publish(tenantId, za.co.handyflow.platform.crm.domain.model.WebhookEvent.LEAD_CONVERTED, customer);
        return toResponse(customer);
    }

    @Transactional
    public StageResponse changeStage(TenantId tenantId, UUID id, LeadStage newStage,
                                     za.co.handyflow.platform.crm.domain.model.LostReason lostReason, String lostNote) {
        var customer = requireActive(tenantId, id);
        var before = customer.getPipelineStage();
        customer.changeStage(newStage, currentUserId(), lostReason, lostNote);
        if (before != newStage) {
            workflowService.fire(tenantId, za.co.handyflow.platform.crm.domain.model.WorkflowTrigger.STAGE_CHANGED, customer, newStage);
            webhookService.publish(tenantId, za.co.handyflow.platform.crm.domain.model.WebhookEvent.STAGE_CHANGED, customer);
        }
        return toStageResponse(customer);
    }

    // ══════════════════════════════════════════════════════════════════════
    // Private helpers
    // ══════════════════════════════════════════════════════════════════════

    private Customer requireActive(TenantId tenantId, UUID id) {
        return customerRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", id.toString()));
    }

    /**
     * Resolve the currently authenticated user's ID from Spring Security.
     *
     * WHY not accept userId as a parameter?
     * If we accept it as a parameter, every controller caller must pass it.
     * With a security context helper, it's resolved once here.
     *
     * WHY return null if no auth?
     * Some operations (e.g. scheduled jobs, system migrations) run without
     * a user principal.  Returning null is correct: the activity log will
     * show performedBy=null meaning "system".  We never silently lose the
     * user when one is present — the cast to UUID will catch that.
     */
    private UUID currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null) {
            return null;
        }
        try {
            return UUID.fromString(auth.getName());
        } catch (Exception e) {
            log.warn("[CRM] Could not resolve userId from SecurityContext: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Convert typed AddressRequest to Map<String,String> for JSONB storage.
     * WHY not store the record directly?
     * JPA/Hibernate maps Map<String,String> to JSONB natively.
     * We can't use a Java record directly as a JSONB value without a custom
     * AttributeConverter (unnecessary complexity for a simple address).
     */
    private Map<String, String> addressToMap(AddressRequest addr) {
        if (addr == null) return null;
        var map = new java.util.LinkedHashMap<String, String>();
        if (addr.street()     != null) map.put("street",     addr.street());
        if (addr.suburb()     != null) map.put("suburb",     addr.suburb());
        if (addr.city()       != null) map.put("city",       addr.city());
        if (addr.province()   != null) map.put("province",   addr.province());
        if (addr.postalCode() != null) map.put("postalCode", addr.postalCode());
        return map.isEmpty() ? null : map;
    }

    /**
     * FIX: backlog 4.2 — dealValue/expectedCloseDate were missing from
     * this mapper even though both the entity field and the DTO field
     * existed — confirmed on inspection and added now.
     */
    private CustomerResponse toResponse(Customer c) {
        return new CustomerResponse(
                c.getId(),
                c.getName(),
                c.getEmail(),
                c.getPhone(),
                c.getAddress(),
                c.getTaxNumber(),
                c.getNotes(),
                c.getOwnerId(),
                c.getDealValue(),
                c.getExpectedCloseDate(),
                c.getCustomerType(),
                c.getStatus(),
                c.getPipelineStage(),
                c.getLeadSource(),
                c.getCustomValues() == null ? Map.of() : c.getCustomValues(),
                c.getLostReason(),
                c.getLostNote(),
                Set.copyOf(c.getTags()),
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }

    private CustomerActivityResponse toActivityResponse(CustomerActivity a) {
        return new CustomerActivityResponse(
                a.getId(),
                a.getActivityType(),
                a.getPayload(),
                a.getNote(),
                a.getPerformedBy(),
                a.getCreatedAt()
        );
    }

    private StageResponse toStageResponse(Customer customer) {
        return new StageResponse(
                customer.getId(),
                customer.getCustomerType().name(),
                customer.getPipelineStage() != null ? customer.getPipelineStage().name() : null
        );
    }

    // FIX: backlog 4.1 — was tenant-admins-only because Customer had no
    // ownership field at all when this was originally written. Now routes
    // to the owner first — same "specific person first, tenant admins as
    // fallback" shape hr.HrService.notifyApprover() already established
    // for leave-approval routing (manager if resolvable, else tenant
    // admins) — reused here for consistency rather than inventing a
    // second fallback pattern for the same kind of decision.
    private void notifyNewLead(TenantId tenantId, Customer customer) {
        try {
            List<Recipient> recipients;
            if (customer.getOwnerId() != null) {
                recipients = userRecipientResolver.resolveUser(tenantId, customer.getOwnerId())
                        .map(List::of)
                        .orElse(null);
            } else {
                recipients = null;
            }
            if (recipients == null || recipients.isEmpty()) {
                recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
            }
            if (recipients.isEmpty()) {
                log.info("[CRM] New lead={} created but no owner or admin recipients could be resolved for tenant={} — not notified",
                        customer.getId(), tenantId);
                return;
            }

            String message = "A new lead has been added to the CRM: " + customer.getName();
            if (customer.getEmail() != null && !customer.getEmail().isBlank()) {
                message += " (" + customer.getEmail() + ")";
            }
            if (customer.getPhone() != null && !customer.getPhone().isBlank()) {
                message += " — " + customer.getPhone();
            }
            message += ". Open the CRM to follow up.";

            notificationService.send(NotificationRequest.builder()
                    .tenantId(tenantId)
                    .type(NotificationType.NEW_LEAD_ASSIGNED)
                    .title("New lead: " + customer.getName())
                    .message(message)
                    .actionUrl(CrmLinks.customer(customer.getId()))
                    .sourceModule("crm")
                    .sourceEntityId(customer.getId().toString())
                    .recipients(recipients)
                    .build());
        } catch (Exception e) {
            // Same principle as every other notification hookup in this
            // codebase: the customer is already saved above and must not
            // be undone by a notification failure.
            log.warn("[CRM] New-lead notification failed for customer={} tenant={}: {}",
                    customer.getId(), tenantId, e.getMessage());
        }
    }

    /** An enquiry arrived for an existing customer: tell the owner, or the tenant admins when there is no owner. */
    private void notifyEnquiry(TenantId tenantId, Customer customer) {
        try {
            List<Recipient> recipients = null;
            if (customer.getOwnerId() != null) {
                recipients = userRecipientResolver.resolveUser(tenantId, customer.getOwnerId()).map(List::of).orElse(null);
            }
            if (recipients == null || recipients.isEmpty()) {
                recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
            }
            if (recipients.isEmpty()) return;
            notificationService.send(NotificationRequest.builder()
                    .tenantId(tenantId)
                    .type(NotificationType.NEW_LEAD_ASSIGNED)
                    .title("New enquiry from " + customer.getName())
                    .message(customer.getName() + " is already a customer and has sent a new enquiry through the web form. "
                            + "It is on their timeline. Open the record to follow up.")
                    .actionUrl(CrmLinks.customer(customer.getId()))
                    .sourceModule("crm")
                    .sourceEntityId(customer.getId().toString())
                    .recipients(recipients)
                    .build());
        } catch (Exception e) {
            log.warn("[CRM] Enquiry notification failed for customer={} tenant={}: {}", customer.getId(), tenantId, e.getMessage());
        }
    }

    private String escapeHtml(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}