package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.*;
import za.co.handyflow.platform.desk.domain.repository.*;
import za.co.handyflow.platform.desk.dto.*;
import za.co.handyflow.platform.shared.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeskService {

    private final DeskTicketRepository   ticketRepo;
    private final DeskCommentRepository  commentRepo;
    private final DeskCategoryRepository categoryRepo;
    private final DeskSlaPolicyRepository slaRepo;
    private final EmailService           emailService;
    private final JdbcTemplate           jdbc;
    private final AuditTrailFacade       auditTrail;

    /** Optional: hands ticket events to automation after they are committed. Not set in plain unit tests. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher events;

    private void fireAutomation(TenantId tenantId, UUID ticketId, String trigger, String status) {
        if (events != null) events.publishEvent(new DeskAutomationEvent(tenantId, ticketId, trigger, status));
    }

    /** Base address for links in emails. Uses the same setting as the rest of the platform (FRONTEND_URL). */
    @Value("${handyflow.desk.inbound-email.domain:}")
    private String inboundDomain = "";
    @Value("${handyflow.desk.inbound-email.prefix:desk}")
    private String inboundPrefix = "desk";

    @Value("${app.frontend.url:https://app.handyflow.co.za}")
    private String frontendUrl = "https://app.handyflow.co.za";

    private static final java.util.Set<String> PRIORITIES = java.util.Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    private static final java.util.Set<String> CHANNELS = java.util.Set.of("INTERNAL", "HELPDESK");

    private static String oneLine(String v) { return v == null ? "" : v.replaceAll("[\\r\\n\\t]+", " "); }
    private static String esc(String v) { return v == null ? "" : HtmlUtils.htmlEscape(v); }
    private static String escMultiline(String v) { return esc(v).replace("\n", "<br/>"); }
    private String appUrl(String path) {
        String base = frontendUrl == null ? "" : frontendUrl.replaceAll("/+$", "");
        return base + path;
    }
    private String staffTicketUrl(DeskTicket t) { return esc(appUrl("/desk/tickets/" + t.getId())); }
    private String customerTicketUrl(DeskTicket t) { return esc(appUrl("/support/" + t.getPublicToken())); }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    /**
     * Next ticket reference, for example HD-2026-000123. Taking the number is one atomic upsert on the company's counter
     * for the year, so two tickets created together cannot share a number and a number is never handed out twice (even if
     * a ticket is later deleted). The year is the company's local year. Older TKT-0001 numbers are left as they are.
     */
    private String nextTicketNumber(TenantId tenantId) {
        String prefix = settingsOf(tenantId).prefix();
        int year = java.time.ZonedDateTime.now(calendarOf(tenantId).calendar().zone()).getYear();
        Long next = jdbc.queryForObject("""
                INSERT INTO desk_ticket_counters (tenant_id, year, last_value) VALUES (?, ?, 1)
                ON CONFLICT (tenant_id, year) DO UPDATE SET last_value = desk_ticket_counters.last_value + 1
                RETURNING last_value
                """, Long.class, tenantId.getValue(), year);
        return DeskTicketNumbers.format(prefix, year, next == null ? 1 : next);
    }

    private void requireUserInTenant(TenantId tenantId, UUID userId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) {
            throw bad("That user is not an active member of this company", "DESK_ASSIGNEE_INVALID");
        }
    }

    private void requireCustomerInTenant(TenantId tenantId, UUID customerId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM customers WHERE id = ? AND tenant_id = ?",
                Integer.class, customerId, tenantId.getValue());
        if (n == null || n == 0) {
            throw bad("Customer not found", "DESK_CUSTOMER_INVALID");
        }
    }

    private void requireCategoryInTenant(TenantId tenantId, UUID categoryId) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM desk_categories WHERE id = ? AND tenant_id = ?",
                Integer.class, categoryId, tenantId.getValue());
        if (n == null || n == 0) {
            throw bad("Category not found", "DESK_CATEGORY_INVALID");
        }
    }

    // ── Summary ───────────────────────────────────────────────────────────────

    /** Counts only the tickets the signed-in person may see, so a hidden ticket never shows up in a number. */
    @Transactional(readOnly = true)
    public DeskSummaryResponse getSummary(TenantId tenantId) {
        var v = DeskAccess.viewerOrSystem();
        String open = "status NOT IN ('RESOLVED','CLOSED')";
        String sql = "SELECT "
                + "COUNT(*) FILTER (WHERE t.status = 'OPEN'), "
                + "COUNT(*) FILTER (WHERE t.status = 'IN_PROGRESS'), "
                + "COUNT(*) FILTER (WHERE t.status IN ('WAITING_ON_CUSTOMER','WAITING_ON_THIRD_PARTY')), "
                + "COUNT(*) FILTER (WHERE t.status IN ('RESOLVED','CLOSED')), "
                + "COUNT(*) FILTER (WHERE t.priority = 'URGENT' AND t." + open + "), "
                + "COUNT(*) FILTER (WHERE t.sla_breached = TRUE AND t." + open + "), "
                + "COUNT(*) FILTER (WHERE t.channel = 'HELPDESK' AND t." + open + "), "
                + "COUNT(*) FILTER (WHERE t.channel = 'INTERNAL' AND t." + open + "), "
                + "COUNT(*) FILTER (WHERE t.resolved_at IS NOT NULL AND t.due_at IS NOT NULL AND t.resolved_at >= NOW() - INTERVAL '30 days' AND t.resolved_at <= t.due_at), "
                + "COUNT(*) FILTER (WHERE t.resolved_at IS NOT NULL AND t.due_at IS NOT NULL AND t.resolved_at >= NOW() - INTERVAL '30 days'), "
                + "COUNT(*) FILTER (WHERE t.resolved_at IS NOT NULL AND t.resolved_at >= NOW() - INTERVAL '30 days') "
                + "FROM desk_tickets t WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND " + DeskVisibilitySql.PREDICATE;
        Object[] args = new Object[1 + DeskVisibilitySql.PLACEHOLDERS];
        args[0] = tenantId.getValue();
        System.arraycopy(DeskVisibilitySql.args(v.viewAll(), v.confidential(), v.userId()), 0, args, 1, DeskVisibilitySql.PLACEHOLDERS);
        long[] c = jdbc.query(sql, rs -> {
            long[] r = new long[11];
            if (rs.next()) for (int i = 0; i < 11; i++) r[i] = rs.getLong(i + 1);
            return r;
        }, args);
        if (c == null) c = new long[11];
        Double compliance = c[9] == 0 ? null : Math.round(1000.0 * c[8] / c[9]) / 10.0;
        return new DeskSummaryResponse(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], compliance, c[10]);
    }

    // ── Tickets ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<TicketResponse> getTickets(TenantId tenantId, String status,
                                           String channel, String priority,
                                           Pageable pageable) {
        return getTickets(tenantId, status, channel, priority, null, pageable);
    }

    @Transactional(readOnly = true)
    public Page<TicketResponse> getTickets(TenantId tenantId, String status, String channel, String priority,
                                           String ticketType, Pageable pageable) {
        var v = DeskAccess.viewerOrSystem();
        String type = ticketType == null || ticketType.isBlank() ? null : ticketType.strip().toUpperCase();
        return ticketRepo.findVisible(tenantId, status, channel, priority, type, v.viewAll(), v.confidential(), v.userId(), pageable)
                .map(t -> toTicketResponse(t, false));
    }

    /** Not read-only: opening a confidential ticket is written to its access log. */
    @Transactional
    public TicketResponse getTicket(TenantId tenantId, UUID id) {
        DeskTicket t = findTicket(tenantId, id);
        DeskAccess.logConfidential(jdbc, tenantId, t, "VIEW");
        return toTicketResponse(t, true);
    }

    @Transactional
    public TicketResponse createTicket(TenantId tenantId, UUID createdBy,
                                       CreateTicketRequest req) {
        String channelIn = req.channel() == null ? "HELPDESK" : req.channel().toUpperCase();
        if (!CHANNELS.contains(channelIn)) throw bad("Channel must be INTERNAL or HELPDESK", "DESK_INVALID_INPUT");
        String explicitPriority = req.priority() == null ? null : req.priority().toUpperCase();
        if (explicitPriority != null && !PRIORITIES.contains(explicitPriority)) {
            throw bad("Priority must be LOW, NORMAL, HIGH or URGENT", "DESK_INVALID_INPUT");
        }
        String typeIn = req.ticketType() == null ? DeskProfiles.DEFAULT_TYPE : req.ticketType().toUpperCase();
        requireTypeAllowed(tenantId, typeIn);
        Classification cls = classify(tenantId, req.impact(), req.urgency(), explicitPriority, req.priorityOverrideReason());
        String priorityIn = cls.priority();
        if (req.categoryId() != null) requireCategoryInTenant(tenantId, req.categoryId());
        if (req.assignedTo() != null) requireUserInTenant(tenantId, req.assignedTo());
        if (req.customerId() != null) requireCustomerInTenant(tenantId, req.customerId());

        // Confidential at creation: staff only, and checked before anything is saved
        boolean confidential = createdBy != null && Boolean.TRUE.equals(req.restricted());
        String confCategory = null;
        List<UUID> confAccess = List.of();
        if (confidential) {
            String problem = DeskVisibility.categoryProblem(req.restrictionCategory());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            confCategory = DeskVisibility.cleanCategory(req.restrictionCategory());
            confAccess = req.accessUserIds() == null ? List.of() : req.accessUserIds().stream().distinct().toList();
            problem = DeskVisibility.accessListProblem(confAccess.size());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            for (UUID u : confAccess) requireUserInTenant(tenantId, u);
        }

        // Generate the ticket reference: HD-2026-000123 (atomic counter per company and year)
        String ticketNumber = nextTicketNumber(tenantId);

        // SLA deadlines from the company's policy (working time when the company uses business hours)
        SlaTimes sla = computeSla(tenantId, priorityIn, Instant.now());
        Instant dueAt = sla.due();

        DeskTicket ticket = DeskTicket.create(
                tenantId, ticketNumber, channelIn,
                req.requesterName(), req.requesterEmail(), req.requesterPhone(),
                req.customerId(), req.subject(), req.description(),
                req.categoryId(), priorityIn, dueAt, createdBy);

        ticket.classify(typeIn, cls.impact(), cls.urgency(), priorityIn, cls.overridden(), cls.reason());
        ticket.applySla(sla.firstResponseDue(), sla.due(), sla.firstResponseHours(), sla.resolutionHours(), sla.business());
        if (req.assignedTo() != null) ticket.assign(req.assignedTo());
        if (confidential) ticket.setRestriction(true, confCategory);
        ticketRepo.save(ticket);
        for (UUID u : confAccess) {
            jdbc.update("INSERT INTO desk_ticket_access (tenant_id, ticket_id, user_id, added_by) VALUES (?, ?, ?, ?)",
                    tenantId.getValue(), ticket.getId(), u, createdBy);
        }

        // Add system comment
        addSystemComment(ticket.getId(), tenantId.getValue(),
                "Ticket created by " + (createdBy != null ? "staff" : "customer portal"));

        if (confidential) {
            addSystemComment(ticket.getId(), tenantId.getValue(),
                    "Raised as confidential (" + confCategory + "); " + confAccess.size() + " other people named");
        }

        // Notify assignee if assigned at creation
        if (req.assignedTo() != null) {
            notifyAssignee(ticket, req.assignedTo());
        }

        // NEW: previously nobody was told a new ticket existed at all,
        // unless it happened to be assigned at creation (which the public
        // portal form never does — a customer has no way to pick an
        // assignee). A ticket submitted via the portal could sit
        // completely unseen until someone happened to check the
        // dashboard. Fires regardless of whether an assignee was also
        // set above — "a new ticket landed in the queue" and "you
        // specifically were assigned this" are two different signals,
        // not a redundant pair.
        notifyTeamNewTicket(ticket);

        if (createdBy != null) {
            auditTrail.record(tenantId, "DESK_TICKET_CREATED", "DESK_TICKET", ticket.getId(), null,
                    Map.of("ticketNumber", ticketNumber, "priority", priorityIn, "channel", channelIn, "type", typeIn));
        }
        if (!confidential) fireAutomation(tenantId, ticket.getId(), "TICKET_CREATED", null);
        log.info("Created ticket={} priority={} channel={}", ticketNumber, priorityIn, channelIn);
        return toTicketResponse(ticket, false);
    }

    @Transactional
    public TicketResponse updateTicket(TenantId tenantId, UUID id, UpdateTicketRequest req) {
        DeskTicket ticket = findTicket(tenantId, id);
        if (!DeskStatusRules.isEditable(ticket.getStatus())) {
            throw new HandyFlowException("A closed ticket cannot be edited; reopen it first",
                    HttpStatus.CONFLICT, "DESK_TICKET_CLOSED");
        }
        String newPriority = req.priority() == null ? null : req.priority().toUpperCase();
        if (newPriority != null && !PRIORITIES.contains(newPriority)) {
            throw bad("Priority must be LOW, NORMAL, HIGH or URGENT", "DESK_INVALID_INPUT");
        }
        if (req.categoryId() != null) requireCategoryInTenant(tenantId, req.categoryId());
        String before = ticket.getPriority();
        if (newPriority != null && !newPriority.equals(before)) rebaseSla(tenantId, ticket, newPriority);
        ticket.updateDetails(req.subject(), req.description(),
                req.categoryId(), newPriority, req.notes());
        ticketRepo.save(ticket);
        if (newPriority != null && !newPriority.equals(before)) {
            auditTrail.record(tenantId, "DESK_TICKET_PRIORITY_CHANGED", "DESK_TICKET", ticket.getId(),
                    Map.of("priority", before), Map.of("priority", newPriority));
        }
        return toTicketResponse(ticket, false);
    }

    @Transactional
    public TicketResponse assignTicket(TenantId tenantId, UUID id, UUID assigneeId) {
        DeskTicket ticket = findTicket(tenantId, id);
        if (!DeskStatusRules.isEditable(ticket.getStatus())) {
            throw new HandyFlowException("A closed ticket cannot be assigned; reopen it first",
                    HttpStatus.CONFLICT, "DESK_TICKET_CLOSED");
        }
        requireUserInTenant(tenantId, assigneeId);
        UUID previous = ticket.getAssignedTo();
        ticket.assign(assigneeId);
        ticketRepo.save(ticket);
        addSystemComment(ticket.getId(), tenantId.getValue(),
                "Ticket assigned to agent");
        auditTrail.record(tenantId, "DESK_TICKET_ASSIGNED", "DESK_TICKET", ticket.getId(),
                previous == null ? null : Map.of("assignedTo", previous.toString()),
                Map.of("assignedTo", assigneeId.toString()));
        notifyAssignee(ticket, assigneeId);
        return toTicketResponse(ticket, false);
    }

    @Transactional
    public TicketResponse updateStatus(TenantId tenantId, UUID id, String action) {
        DeskTicket ticket = findTicket(tenantId, id);
        String act = action == null ? "" : action.toUpperCase();
        if (!DeskStatusRules.isKnownAction(act)) {
            throw new HandyFlowException("Unknown action: " + action, HttpStatus.BAD_REQUEST, "INVALID_ACTION");
        }
        if (!DeskStatusRules.allowed(ticket.getStatus(), act)) {
            throw new HandyFlowException("Cannot " + act + " a ticket that is " + ticket.getStatus(),
                    HttpStatus.CONFLICT, "DESK_INVALID_TRANSITION");
        }
        if (ticket.isAwaitingApproval() && ("START".equals(act) || "RESOLVE".equals(act))) {
            throw new HandyFlowException("This request is waiting for approval and cannot be started or resolved yet",
                    HttpStatus.CONFLICT, "DESK_APPROVAL_PENDING");
        }
        String fromStatus = ticket.getStatus();
        if ("START".equals(act) || "RESOLVE".equals(act)) extendForWorkingTimePause(tenantId, ticket);
        switch (act) {
            case "START"           -> ticket.startProgress();
            case "WAIT_CUSTOMER"   -> ticket.waitOnCustomer();
            case "WAIT_THIRD_PARTY"-> ticket.waitOnThirdParty();
            case "RESOLVE"         -> { ticket.resolve(); notifyRequesterResolved(ticket); }
            case "CLOSE"           -> ticket.close();
            case "REOPEN"          -> ticket.reopen();
            default -> throw new HandyFlowException(
                    "Unknown action: " + action, HttpStatus.BAD_REQUEST, "INVALID_ACTION");
        }
        ticketRepo.save(ticket);
        addSystemComment(ticket.getId(), tenantId.getValue(),
                "Status changed to " + ticket.getStatus());
        auditTrail.record(tenantId, "DESK_TICKET_STATUS_CHANGED", "DESK_TICKET", ticket.getId(),
                Map.of("status", fromStatus), Map.of("status", ticket.getStatus(), "action", act));
        fireAutomation(tenantId, ticket.getId(), "STATUS_CHANGED", ticket.getStatus());
        return toTicketResponse(ticket, false);
    }

    // ── Comments ──────────────────────────────────────────────────────────────

    @Transactional
    public TicketResponse addComment(TenantId tenantId, UUID id,
                                     DeskAddCommentRequest req, String staffName) {
        DeskTicket ticket = findTicket(tenantId, id);

        DeskComment comment = DeskComment.create(
                id, tenantId.getValue(), staffName, "TEAM",
                req.internal(), req.body());
        commentRepo.save(comment);

        // Record first response if this is the first team reply
        if (!req.internal()) {
            ticket.recordFirstResponse();
            ticketRepo.save(ticket);

            // Notify requester of reply
            if (ticket.getRequesterEmail() != null) {
                notifyRequesterReply(ticket, req.body(), staffName);
            }
        }

        return toTicketResponse(ticket, true);
    }

    // ── PUBLIC endpoints (no auth — customer portal) ──────────────────────────

    @Transactional
    public TicketResponse createPublicTicket(TenantId tenantId, CreateTicketRequest req) {
        return createTicket(tenantId, null, req);
    }

    @Transactional(readOnly = true)
    public PublicTicketResponse getTicketByToken(String token) {
        DeskTicket ticket = ticketRepo.findByPublicToken(token)
                .orElseThrow(() -> new HandyFlowException(
                        "Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));

        // Only return non-internal comments to the customer
        List<DeskCommentResponse> comments = commentRepo
                .findByTicketIdAndIsInternalFalseOrderByCreatedAtAsc(ticket.getId())
                .stream().map(this::toCommentResponse).toList();

        return new PublicTicketResponse(
                ticket.getId(), ticket.getTicketNumber(),
                ticket.getSubject(), ticket.getStatus(), ticket.getPriority(),
                ticket.getCreatedAt(), ticket.getUpdatedAt(), comments);
    }

    /**
     * A customer's reply from the portal. What it does depends on the ticket's status (see DeskReopenRules): it just
     * joins the thread, resumes a ticket that was waiting on the customer, reopens a recently resolved ticket, or - for a
     * closed ticket or one resolved past the reopening window - starts a linked follow-up ticket.
     */
    @Transactional
    public PortalReplyResult addCustomerComment(String token, DeskAddCommentRequest req) {
        DeskTicket ticket = ticketRepo.findByPublicToken(token)
                .orElseThrow(() -> new HandyFlowException(
                        "Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));

        String authorName = PublicTicketIntake.replyAuthor(req.authorName());
        String body = PublicTicketIntake.replyBody(req.body());
        TenantId tenantId = ticket.getTenantId();
        Settings st = settingsOf(tenantId);
        DeskReopenRules.Action action = DeskReopenRules.onCustomerReply(
                ticket.getStatus(), ticket.getResolvedAt(), Instant.now(), st.reopenWindowDays());

        if (action == DeskReopenRules.Action.FOLLOW_UP) return createFollowUp(ticket, authorName, body);

        // The same message delivered twice (an email or webhook retry) must not add a second comment or reopen twice.
        Integer same = jdbc.queryForObject("""
                SELECT COUNT(*) FROM desk_comments WHERE ticket_id = ? AND author_type = 'CUSTOMER' AND body = ?
                AND created_at > NOW() - INTERVAL '2 minutes'
                """, Integer.class, ticket.getId(), body);
        if (same != null && same > 0) {
            log.info("Ignored repeated customer reply on ticket={}", ticket.getTicketNumber());
            return PortalReplyResult.plain();
        }

        DeskComment comment = DeskComment.create(
                ticket.getId(), tenantId.getValue(), authorName, "CUSTOMER", false, body);
        commentRepo.save(comment);

        String note = null;
        boolean reopened = false;
        String previous = ticket.getStatus();
        if (action == DeskReopenRules.Action.RESUME) {
            extendForWorkingTimePause(tenantId, ticket);
            ticket.startProgress();
            ticketRepo.save(ticket);
        } else if (action == DeskReopenRules.Action.REOPEN) {
            Instant resolvedAt = ticket.getResolvedAt();
            ticket.reopenByCustomer();
            if ("RESTART".equals(st.reopenSlaPolicy())) {
                SlaTimes sla = computeSla(tenantId, ticket.getPriority(), Instant.now());
                ticket.restartResolutionClock(sla.due(), sla.resolutionHours(), sla.business());
            }
            ticketRepo.save(ticket);
            jdbc.update("""
                    INSERT INTO desk_reopen_events (tenant_id, ticket_id, from_status, resolved_at, reason, comment_id)
                    VALUES (?, ?, ?, ?, 'CUSTOMER_REPLY', ?)
                    """, tenantId.getValue(), ticket.getId(), previous,
                    resolvedAt == null ? null : java.sql.Timestamp.from(resolvedAt), comment.getId());
            addSystemComment(ticket.getId(), tenantId.getValue(),
                    "Reopened by the customer's reply (it was " + previous + "). Status is now IN_PROGRESS.");
            auditTrail.record(tenantId, "DESK_TICKET_REOPENED", "DESK_TICKET", ticket.getId(),
                    Map.of("status", previous), Map.of("status", "IN_PROGRESS", "reason", "CUSTOMER_REPLY"));
            reopened = true;
            note = "[This ticket was resolved and has been reopened by this reply.]";
        }

        // Tells the assigned agent, or the team when nobody is assigned, in one message (also when the reply reopened it).
        notifyOfCustomerReply(ticket, note == null ? body : note + "\n\n" + body, authorName);

        fireAutomation(tenantId, ticket.getId(), "CUSTOMER_REPLIED", ticket.getStatus());
        log.info("Customer comment added to ticket={} reopened={}", ticket.getTicketNumber(), reopened);
        return new PortalReplyResult(reopened, false, null, null);
    }

    /** A customer replied to a closed (or long-resolved) ticket: start a linked follow-up and leave the old case as it was. */
    private PortalReplyResult createFollowUp(DeskTicket parent, String authorName, String body) {
        TenantId tenantId = parent.getTenantId();
        String description = DeskFollowUps.description(parent.getTicketNumber(), parent.getStatus(), body);

        // A repeated delivery of the same reply returns the follow-up that already exists.
        List<String[]> existing = jdbc.query("""
                SELECT ticket_number, public_token FROM desk_tickets
                WHERE tenant_id = ? AND parent_ticket_id = ? AND description = ? AND created_at > NOW() - INTERVAL '2 minutes'
                ORDER BY created_at LIMIT 1
                """, (rs, i) -> new String[]{rs.getString(1), rs.getString(2)}, tenantId.getValue(), parent.getId(), description);
        if (existing != null && !existing.isEmpty()) {
            return new PortalReplyResult(false, true, existing.get(0)[1], existing.get(0)[0]);
        }

        boolean fromMatrix = parent.getImpact() != null && parent.getUrgency() != null;
        String type = DeskProfiles.isTypeAllowed(profileOf(tenantId), parent.getTicketType()) ? parent.getTicketType() : null;
        CreateTicketRequest req = new CreateTicketRequest(parent.getChannel(), parent.getRequesterName(),
                parent.getRequesterEmail(), parent.getRequesterPhone(), parent.getCustomerId(),
                DeskFollowUps.subject(parent.getSubject()), description, parent.getCategoryId(),
                fromMatrix ? null : parent.getPriority(), null, type,
                fromMatrix ? parent.getImpact() : null, fromMatrix ? parent.getUrgency() : null, null);
        TicketResponse created = createTicket(tenantId, null, req);

        DeskTicket child = ticketRepo.findByIdAndTenantId(created.id(), tenantId).orElseThrow();
        child.linkToParent(parent.getId());
        ticketRepo.save(child);
        addSystemComment(child.getId(), tenantId.getValue(),
                "Follow-up to " + parent.getTicketNumber() + ", which was " + parent.getStatus() + " when the customer replied.");
        addSystemComment(parent.getId(), tenantId.getValue(),
                "The customer replied while this ticket was " + parent.getStatus()
                        + ", so a follow-up ticket (" + child.getTicketNumber() + ") was created.");
        auditTrail.record(tenantId, "DESK_FOLLOW_UP_CREATED", "DESK_TICKET", child.getId(), null,
                Map.of("parentTicketNumber", parent.getTicketNumber(), "ticketNumber", child.getTicketNumber()));
        // With nobody assigned the team has just been told about the new ticket; an assigned agent is told directly.
        if (parent.getAssignedTo() != null) {
            notifyOfCustomerReply(parent, "[Follow-up " + child.getTicketNumber() + " was created for this reply.]\n\n" + body, authorName);
        }
        log.info("Follow-up {} created for ticket={}", child.getTicketNumber(), parent.getTicketNumber());
        return new PortalReplyResult(false, true, child.getPublicToken(), child.getTicketNumber());
    }

    // ── Categories ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DeskCategoryResponse> getCategories(TenantId tenantId) {
        return categoryRepo.findByTenantIdAndActiveTrueOrderBySortOrderAsc(tenantId)
                .stream().map(c -> new DeskCategoryResponse(
                        c.getId(), c.getName(), c.getDescription(),
                        c.getColor(), c.getSortOrder()))
                .toList();
    }

    /** Every category, switched-off ones too, with how many tickets use each (for the category screen). */
    @Transactional(readOnly = true)
    public List<DeskCategoryAdminResponse> getAllCategories(TenantId tenantId) {
        List<DeskCategoryAdminResponse> r = jdbc.query("""
                SELECT c.id, c.name, c.description, c.color, c.sort_order, c.active,
                       (SELECT COUNT(*) FROM desk_tickets t WHERE t.category_id = c.id AND t.deleted_at IS NULL)
                FROM desk_categories c WHERE c.tenant_id = ? ORDER BY c.active DESC, c.sort_order, c.name
                """, (rs, i) -> new DeskCategoryAdminResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getInt(5), rs.getBoolean(6), rs.getLong(7)), tenantId.getValue());
        return r == null ? List.of() : r;
    }

    private void requireCategoryDetails(TenantId tenantId, UUID selfId, String name, String description, String color, int sortOrder) {
        String problem = DeskCategoryRules.problem(name, description, color, sortOrder);
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        Integer same = jdbc.queryForObject(
                "SELECT COUNT(*) FROM desk_categories WHERE tenant_id = ? AND LOWER(name) = LOWER(?) AND (?::uuid IS NULL OR id <> ?::uuid)",
                Integer.class, tenantId.getValue(), name.strip(), selfId, selfId);
        if (same != null && same > 0) {
            throw new HandyFlowException("There is already a category with that name", HttpStatus.CONFLICT, "DESK_CATEGORY_DUPLICATE");
        }
    }

    @Transactional
    public DeskCategoryResponse createCategory(TenantId tenantId, CreateCategoryRequest req) {
        requireCategoryDetails(tenantId, null, req.name(), req.description(), req.color(), req.sortOrder());
        DeskCategory cat = DeskCategory.create(tenantId, req.name().strip(),
                DeskCategoryRules.blankToNull(req.description()), DeskCategoryRules.blankToNull(req.color()), req.sortOrder());
        categoryRepo.save(cat);
        return new DeskCategoryResponse(cat.getId(), cat.getName(),
                cat.getDescription(), cat.getColor(), cat.getSortOrder());
    }

    /** Rename, recolour, reorder, or switch a category off. Tickets keep a category that is switched off; it just stops being offered. */
    @Transactional
    public DeskCategoryAdminResponse updateCategory(TenantId tenantId, UUID id, UpdateCategoryRequest req) {
        DeskCategory cat = categoryRepo.findById(id).filter(c -> c.getTenantId().equals(tenantId))
                .orElseThrow(() -> new HandyFlowException("Category not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        requireCategoryDetails(tenantId, id, req.name(), req.description(), req.color(), req.sortOrder());
        cat.update(req.name().strip(), DeskCategoryRules.blankToNull(req.description()), DeskCategoryRules.blankToNull(req.color()),
                req.sortOrder(), req.active() == null || req.active());
        categoryRepo.save(cat);
        auditTrail.record(tenantId, "DESK_CATEGORY_UPDATED", "DESK_CATEGORY", cat.getId(), null,
                Map.of("name", cat.getName(), "active", cat.isActive()));
        return getAllCategories(tenantId).stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    // ── SLA policies ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<DeskSlaPolicy> getSlaPolocies(TenantId tenantId) {
        return slaRepo.findByTenantId(tenantId);
    }

    @Transactional
    public void updateSlaPolicies(TenantId tenantId, List<UpdateSlaPolicyRequest> policies) {
        for (UpdateSlaPolicyRequest req : policies) {
            if (req.priority() == null || !PRIORITIES.contains(req.priority().toUpperCase())) {
                throw bad("Priority must be LOW, NORMAL, HIGH or URGENT", "DESK_INVALID_INPUT");
            }
            if (req.firstResponseHours() > req.resolutionHours()) {
                throw bad("First response hours cannot exceed resolution hours", "DESK_INVALID_INPUT");
            }
        }
        for (UpdateSlaPolicyRequest req : policies) {
            slaRepo.findByTenantIdAndPriority(tenantId, req.priority())
                    .ifPresentOrElse(existing -> {
                        // Update via JDBC — no setters on entity
                        jdbc.update("""
                            UPDATE desk_sla_policies
                            SET first_response_hours = ?, resolution_hours = ?
                            WHERE id = ?
                            """, req.firstResponseHours(), req.resolutionHours(), existing.getId());
                    }, () -> {
                        DeskSlaPolicy policy = DeskSlaPolicy.create(tenantId,
                                req.priority(), req.firstResponseHours(), req.resolutionHours());
                        slaRepo.save(policy);
                    });
            auditTrail.record(tenantId, "DESK_SLA_POLICY_CHANGED", "DESK_SLA_POLICY", tenantId.getValue(), null,
                    Map.of("priority", req.priority(), "firstResponseHours", req.firstResponseHours(),
                            "resolutionHours", req.resolutionHours()));
        }
    }

    // ── Scheduler: mark SLA breaches ─────────────────────────────────────────

    @Transactional
    public void checkSlaBreaches() {
        List<DeskTicket> breached = ticketRepo.findSlaBreaches(Instant.now());
        breached.forEach(ticket -> {
            ticket.markSlaBreached();
            ticketRepo.save(ticket);
            recordSlaEvent(ticket, "RESOLUTION", "BREACH", 100);
            log.warn("SLA breached for ticket={}", ticket.getTicketNumber());
        });
        if (!breached.isEmpty()) {
            log.info("Marked {} tickets as SLA breached", breached.size());
        }
        List<DeskTicket> late = ticketRepo.findFirstResponseBreaches(Instant.now());
        late.forEach(ticket -> {
            ticket.markFirstResponseBreached();
            ticketRepo.save(ticket);
            recordSlaEvent(ticket, "FIRST_RESPONSE", "BREACH", 100);
            log.warn("First response overdue for ticket={}", ticket.getTicketNumber());
        });
        if (!late.isEmpty()) {
            log.info("Marked {} tickets as first-response overdue", late.size());
        }
        sendSlaWarnings();
    }

    @Transactional
    public TicketResponse addComment(TenantId tenantId, UUID ticketId,
                                     DeskAddCommentRequest req, UUID createdBy) {
        String staffName = fetchUserName(createdBy);
        if (staffName == null || staffName.isBlank()) staffName = "Support Agent";
        return addComment(tenantId, ticketId, req, staffName);
    }

    // FIX: slug resolution moved from controller to service.
    @Transactional
    public TicketResponse createPublicTicketBySlug(String slug, CreateTicketRequest req) {
        String tenantIdStr;
        try {
            tenantIdStr = jdbc.queryForObject(
                    "SELECT id::text FROM tenants WHERE slug = ?", String.class, slug);
        } catch (EmptyResultDataAccessException e) {
            throw new HandyFlowException("Company not found",
                    org.springframework.http.HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        // The caller is anonymous: keep only what they may set (see PublicTicketIntake).
        return createPublicTicket(TenantId.of(tenantIdStr), PublicTicketIntake.sanitise(req));
    }


    // ── Phase 1a: profile, ticket types, priority matrix ──────────────────────

    private record Classification(String impact, String urgency, String priority, boolean overridden, String reason) {}

    private String profileOf(TenantId tenantId) {
        List<String> r = jdbc.queryForList("SELECT operating_profile FROM desk_settings WHERE tenant_id = ?",
                String.class, tenantId.getValue());
        return r == null || r.isEmpty() ? DeskProfiles.BUSINESS_HELPDESK : r.get(0);
    }

    private void requireTypeAllowed(TenantId tenantId, String type) {
        if (!DeskProfiles.isTypeAllowed(profileOf(tenantId), type)) {
            throw bad("Ticket type " + type + " is not offered by this company's Desk profile", "DESK_TYPE_NOT_ALLOWED");
        }
    }

    private Map<String, String> matrixOverrides(TenantId tenantId) {
        Map<String, String> out = new java.util.HashMap<>();
        List<String[]> rows = jdbc.query(
                "SELECT impact, urgency, priority FROM desk_priority_matrix WHERE tenant_id = ?",
                (rs, i) -> new String[]{rs.getString(1), rs.getString(2), rs.getString(3)}, tenantId.getValue());
        if (rows != null) rows.forEach(r -> out.put(DeskPriorityMatrix.key(r[0], r[1]), r[2]));
        return out;
    }

    /** Works out the priority from impact and urgency; a different explicit priority is an override and needs a reason. */
    private Classification classify(TenantId tenantId, String impactIn, String urgencyIn,
                                    String explicitPriority, String overrideReason) {
        String impact = impactIn == null || impactIn.isBlank() ? null : impactIn.toUpperCase();
        String urgency = urgencyIn == null || urgencyIn.isBlank() ? null : urgencyIn.toUpperCase();
        if (impact == null && urgency == null) {
            return new Classification(null, null, explicitPriority == null ? "NORMAL" : explicitPriority, false, null);
        }
        if (impact == null || urgency == null) {
            throw bad("Give both impact and urgency, or neither", "DESK_INVALID_INPUT");
        }
        if (!DeskPriorityMatrix.LEVELS.contains(impact) || !DeskPriorityMatrix.LEVELS.contains(urgency)) {
            throw bad("Impact and urgency must be LOW, MEDIUM or HIGH", "DESK_INVALID_INPUT");
        }
        String computed = DeskPriorityMatrix.resolve(impact, urgency, matrixOverrides(tenantId));
        if (explicitPriority == null || explicitPriority.equals(computed)) {
            return new Classification(impact, urgency, computed, false, null);
        }
        if (overrideReason == null || overrideReason.isBlank()) {
            throw bad("A reason is required to override the calculated priority (" + computed + ")", "DESK_OVERRIDE_REASON_REQUIRED");
        }
        return new Classification(impact, urgency, explicitPriority, true, overrideReason.strip());
    }

    private record Settings(String profile, String prefix, int reopenWindowDays, String reopenSlaPolicy) {}

    /** The company's Desk settings, with the defaults for a company that has never saved any. */
    private Settings settingsOf(TenantId tenantId) {
        List<Settings> r = jdbc.query(
                "SELECT operating_profile, ticket_prefix, reopen_window_days, reopen_sla_policy FROM desk_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4)), tenantId.getValue());
        return r == null || r.isEmpty()
                ? new Settings(DeskProfiles.BUSINESS_HELPDESK, DeskTicketNumbers.DEFAULT_PREFIX,
                        DeskReopenRules.DEFAULT_WINDOW_DAYS, DeskReopenRules.DEFAULT_SLA_POLICY)
                : r.get(0);
    }

    private DeskSettingsResponse settingsResponse(TenantId tenantId, Settings st) {
        int year = java.time.ZonedDateTime.now(calendarOf(tenantId).calendar().zone()).getYear();
        return new DeskSettingsResponse(st.profile(), DeskProfiles.typesFor(st.profile()), portalSlugOf(tenantId),
                st.prefix(), DeskTicketNumbers.format(st.prefix(), year, 123), st.reopenWindowDays(), st.reopenSlaPolicy());
    }

    @Transactional(readOnly = true)
    public DeskSettingsResponse getSettings(TenantId tenantId) {
        return settingsResponse(tenantId, settingsOf(tenantId));
    }

    @Transactional
    public DeskSettingsResponse updateSettings(TenantId tenantId, UpdateDeskSettingsRequest req) {
        String profile = req.operatingProfile() == null ? "" : req.operatingProfile().toUpperCase();
        if (!DeskProfiles.isValidProfile(profile)) {
            throw bad("Profile must be BUSINESS_HELPDESK or IT_ESM", "DESK_INVALID_INPUT");
        }
        Settings before = settingsOf(tenantId);
        String prefix = before.prefix();
        if (req.ticketPrefix() != null) {
            String problem = DeskTicketNumbers.prefixProblem(req.ticketPrefix());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            prefix = DeskTicketNumbers.cleanPrefix(req.ticketPrefix());
        }
        int window = before.reopenWindowDays();
        if (req.reopenWindowDays() != null) {
            String problem = DeskReopenRules.windowProblem(req.reopenWindowDays());
            if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
            window = req.reopenWindowDays();
        }
        String slaPolicy = before.reopenSlaPolicy();
        if (req.reopenSlaPolicy() != null) {
            String p = req.reopenSlaPolicy().strip().toUpperCase();
            if (!DeskReopenRules.SLA_POLICIES.contains(p)) throw bad("Reopen SLA policy must be RESTART or CONTINUE", "DESK_INVALID_INPUT");
            slaPolicy = p;
        }
        jdbc.update("""
                INSERT INTO desk_settings (tenant_id, operating_profile, ticket_prefix, reopen_window_days, reopen_sla_policy, updated_at)
                VALUES (?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET operating_profile = EXCLUDED.operating_profile,
                    ticket_prefix = EXCLUDED.ticket_prefix, reopen_window_days = EXCLUDED.reopen_window_days,
                    reopen_sla_policy = EXCLUDED.reopen_sla_policy, updated_at = NOW()
                """, tenantId.getValue(), profile, prefix, window, slaPolicy);
        Settings after = new Settings(profile, prefix, window, slaPolicy);
        if (!before.profile().equals(profile)) {
            auditTrail.record(tenantId, "DESK_PROFILE_CHANGED", "DESK_SETTINGS", tenantId.getValue(),
                    Map.of("profile", before.profile()), Map.of("profile", profile));
        }
        if (!before.prefix().equals(prefix) || before.reopenWindowDays() != window || !before.reopenSlaPolicy().equals(slaPolicy)) {
            auditTrail.record(tenantId, "DESK_TICKET_SETTINGS_CHANGED", "DESK_SETTINGS", tenantId.getValue(),
                    Map.of("ticketPrefix", before.prefix(), "reopenWindowDays", before.reopenWindowDays(), "reopenSlaPolicy", before.reopenSlaPolicy()),
                    Map.of("ticketPrefix", prefix, "reopenWindowDays", window, "reopenSlaPolicy", slaPolicy));
        }
        return settingsResponse(tenantId, after);
    }

    private String portalSlugOf(TenantId tenantId) {
        List<String> r = jdbc.queryForList("SELECT slug FROM tenants WHERE id = ?", String.class, tenantId.getValue());
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    /** The full 3x3 grid, with the company's overrides applied. */
    @Transactional(readOnly = true)
    public List<PriorityMatrixCell> getPriorityMatrix(TenantId tenantId) {
        Map<String, String> o = matrixOverrides(tenantId);
        java.util.ArrayList<PriorityMatrixCell> out = new java.util.ArrayList<>();
        for (String impact : new String[]{"HIGH", "MEDIUM", "LOW"}) {
            for (String urgency : new String[]{"HIGH", "MEDIUM", "LOW"}) {
                out.add(new PriorityMatrixCell(impact, urgency, DeskPriorityMatrix.resolve(impact, urgency, o)));
            }
        }
        return out;
    }

    @Transactional
    public List<PriorityMatrixCell> updatePriorityMatrix(TenantId tenantId, List<PriorityMatrixCell> cells) {
        for (PriorityMatrixCell c : cells) {
            String i = c.impact() == null ? "" : c.impact().toUpperCase();
            String u = c.urgency() == null ? "" : c.urgency().toUpperCase();
            String p = c.priority() == null ? "" : c.priority().toUpperCase();
            if (!DeskPriorityMatrix.LEVELS.contains(i) || !DeskPriorityMatrix.LEVELS.contains(u)
                    || !DeskPriorityMatrix.PRIORITIES.contains(p)) {
                throw bad("Each cell needs impact and urgency (LOW, MEDIUM, HIGH) and a priority (LOW, NORMAL, HIGH, URGENT)",
                        "DESK_INVALID_INPUT");
            }
        }
        for (PriorityMatrixCell c : cells) {
            jdbc.update("""
                    INSERT INTO desk_priority_matrix (tenant_id, impact, urgency, priority) VALUES (?, ?, ?, ?)
                    ON CONFLICT (tenant_id, impact, urgency) DO UPDATE SET priority = EXCLUDED.priority
                    """, tenantId.getValue(), c.impact().toUpperCase(), c.urgency().toUpperCase(), c.priority().toUpperCase());
        }
        auditTrail.record(tenantId, "DESK_PRIORITY_MATRIX_CHANGED", "DESK_SETTINGS", tenantId.getValue(), null,
                Map.of("cells", cells.size()));
        return getPriorityMatrix(tenantId);
    }

    /** Staff set type, impact, urgency and priority on an existing ticket. */
    @Transactional
    public TicketResponse classifyTicket(TenantId tenantId, UUID id, ClassifyTicketRequest req) {
        DeskTicket ticket = findTicket(tenantId, id);
        if (!DeskStatusRules.isEditable(ticket.getStatus())) {
            throw new HandyFlowException("A closed ticket cannot be edited; reopen it first",
                    HttpStatus.CONFLICT, "DESK_TICKET_CLOSED");
        }
        String type = req.ticketType() == null ? ticket.getTicketType() : req.ticketType().toUpperCase();
        requireTypeAllowed(tenantId, type);
        String explicit = req.priority() == null ? null : req.priority().toUpperCase();
        if (explicit != null && !PRIORITIES.contains(explicit)) {
            throw bad("Priority must be LOW, NORMAL, HIGH or URGENT", "DESK_INVALID_INPUT");
        }
        Classification cls = classify(tenantId, req.impact(), req.urgency(),
                explicit == null && req.impact() == null && req.urgency() == null ? ticket.getPriority() : explicit,
                req.overrideReason());
        Map<String, String> before = Map.of("type", ticket.getTicketType(), "priority", ticket.getPriority());
        if (!cls.priority().equals(ticket.getPriority())) rebaseSla(tenantId, ticket, cls.priority());
        ticket.classify(type, cls.impact(), cls.urgency(), cls.priority(), cls.overridden(), cls.reason());
        ticketRepo.save(ticket);
        auditTrail.record(tenantId, "DESK_TICKET_CLASSIFIED", "DESK_TICKET", ticket.getId(), before,
                Map.of("type", type, "priority", cls.priority(), "overridden", cls.overridden()));
        return toTicketResponse(ticket, false);
    }


    // ── Phase 2a: business-hours SLA ──────────────────────────────────────────

    private record CalendarSettings(DeskBusinessTime.Calendar calendar, boolean useBusinessHours) {}

    private record SlaTimes(Instant firstResponseDue, Instant due, Integer firstResponseHours, Integer resolutionHours, boolean business) {}

    private static final List<String> DAY_CODES = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");

    private static java.time.DayOfWeek dayOf(String code) {
        return java.time.DayOfWeek.of(DAY_CODES.indexOf(code) + 1);
    }

    /** The company's calendar; a company with none uses Mon-Fri 08:00-17:00 South African time, with business hours off. */
    private CalendarSettings calendarOf(TenantId tenantId) {
        List<Object[]> rows = jdbc.query(
                "SELECT time_zone, work_start, work_end, work_days, use_business_hours FROM desk_business_calendar WHERE tenant_id = ?",
                (rs, i) -> new Object[]{rs.getString(1), rs.getTime(2).toLocalTime(), rs.getTime(3).toLocalTime(),
                        rs.getString(4), rs.getBoolean(5)}, tenantId.getValue());
        if (rows == null || rows.isEmpty()) return new CalendarSettings(DeskBusinessTime.Calendar.standard(), false);
        Object[] r = rows.get(0);
        java.util.Set<java.time.DayOfWeek> days = new java.util.HashSet<>();
        for (String d : ((String) r[3]).split(",")) {
            if (DAY_CODES.contains(d.trim())) days.add(dayOf(d.trim()));
        }
        List<java.time.LocalDate> hol = jdbc.query("SELECT holiday_date FROM desk_holidays WHERE tenant_id = ?",
                (rs, i) -> rs.getDate(1).toLocalDate(), tenantId.getValue());
        return new CalendarSettings(new DeskBusinessTime.Calendar(java.time.ZoneId.of((String) r[0]), (java.time.LocalTime) r[1],
                (java.time.LocalTime) r[2], days, hol == null ? java.util.Set.of() : new java.util.HashSet<>(hol)), (Boolean) r[4]);
    }

    private SlaTimes computeSla(TenantId tenantId, String priority, Instant start) {
        CalendarSettings cs = calendarOf(tenantId);
        boolean business = cs.useBusinessHours();
        var policy = slaRepo.findByTenantIdAndPriority(tenantId, priority);
        if (policy.isEmpty()) { // no policy: 72 hours to resolve, no first-response target (as before)
            return new SlaTimes(null, DeskBusinessTime.addHours(start, 72, business, cs.calendar()), null, 72, business);
        }
        int fr = policy.get().getFirstResponseHours(), res = policy.get().getResolutionHours();
        return new SlaTimes(DeskBusinessTime.addHours(start, fr, business, cs.calendar()),
                DeskBusinessTime.addHours(start, res, business, cs.calendar()), fr, res, business);
    }

    /** When a working-time ticket resumes, push its deadline out by the working time it spent paused. */
    private void extendForWorkingTimePause(TenantId tenantId, DeskTicket t) {
        if (!t.isSlaBusinessHours() || t.getPausedAt() == null || t.getDueAt() == null) return;
        DeskBusinessTime.Calendar cal = calendarOf(tenantId).calendar();
        long paused = DeskBusinessTime.workingSecondsBetween(t.getPausedAt(), Instant.now(), cal);
        t.moveDueAt(DeskBusinessTime.addWorkingSeconds(t.getDueAt(), paused, cal));
    }

    /**
     * Re-works the deadlines for a new priority, measured from the ticket's creation, keeping any time already
     * added for pauses. Resolved and closed tickets are left alone.
     */
    private void rebaseSla(TenantId tenantId, DeskTicket t, String newPriority) {
        if (!t.isOpen()) return;
        var policy = slaRepo.findByTenantIdAndPriority(tenantId, newPriority);
        if (policy.isEmpty()) return;
        DeskBusinessTime.Calendar cal = calendarOf(tenantId).calendar();
        boolean business = t.isSlaBusinessHours();
        int newFr = policy.get().getFirstResponseHours(), newRes = policy.get().getResolutionHours();
        Instant created = t.getCreatedAt();
        Instant base = DeskBusinessTime.addHours(created, newRes, business, cal);
        Instant newDue = base;
        if (t.getDueAt() != null && t.getSlaResolutionHours() != null) {
            Instant oldBase = DeskBusinessTime.addHours(created, t.getSlaResolutionHours(), business, cal);
            long extra = business
                    ? DeskBusinessTime.workingSecondsBetween(oldBase, t.getDueAt(), cal)
                    : Math.max(0, java.time.Duration.between(oldBase, t.getDueAt()).getSeconds());
            newDue = business ? DeskBusinessTime.addWorkingSeconds(base, extra, cal) : base.plusSeconds(extra);
        }
        Instant newFrDue = t.getFirstResponseAt() == null
                ? DeskBusinessTime.addHours(created, newFr, business, cal) : t.getFirstResponseDueAt();
        t.applySla(newFrDue, newDue, newFr, newRes, business);
    }

    @Transactional(readOnly = true)
    public BusinessCalendarDto getBusinessCalendar(TenantId tenantId) {
        CalendarSettings cs = calendarOf(tenantId);
        DeskBusinessTime.Calendar c = cs.calendar();
        List<String> days = DAY_CODES.stream().filter(d -> c.days().contains(dayOf(d))).toList();
        List<BusinessCalendarDto.Holiday> hol = jdbc.query(
                "SELECT holiday_date, name FROM desk_holidays WHERE tenant_id = ? ORDER BY holiday_date",
                (rs, i) -> new BusinessCalendarDto.Holiday(rs.getDate(1).toLocalDate(), rs.getString(2)), tenantId.getValue());
        return new BusinessCalendarDto(c.zone().getId(), c.start().toString(), c.end().toString(), days,
                cs.useBusinessHours(), hol == null ? List.of() : hol);
    }

    /** Saves the calendar. Tickets already created keep the deadlines they have; new tickets and priority changes use it. */
    @Transactional
    public BusinessCalendarDto updateBusinessCalendar(TenantId tenantId, BusinessCalendarDto req) {
        java.time.ZoneId zone;
        java.time.LocalTime start, end;
        try {
            zone = java.time.ZoneId.of(req.timeZone());
            start = java.time.LocalTime.parse(req.workStart());
            end = java.time.LocalTime.parse(req.workEnd());
        } catch (RuntimeException e) {
            throw bad("Time zone must be a valid zone name and times must look like 08:00", "DESK_INVALID_INPUT");
        }
        if (!end.isAfter(start)) throw bad("Work end must be after work start", "DESK_INVALID_INPUT");
        List<String> days = req.workDays() == null ? List.of() : req.workDays().stream().map(String::toUpperCase).distinct().toList();
        if (days.isEmpty() || !DAY_CODES.containsAll(days)) {
            throw bad("Choose at least one working day (MON to SUN)", "DESK_INVALID_INPUT");
        }
        List<BusinessCalendarDto.Holiday> holidays = req.holidays() == null ? List.of() : req.holidays();
        if (holidays.size() > 200 || holidays.stream().anyMatch(h -> h.date() == null || h.name() == null || h.name().isBlank() || h.name().length() > 120)) {
            throw bad("Each holiday needs a date and a name (at most 120 characters), and there can be at most 200", "DESK_INVALID_INPUT");
        }
        jdbc.update("""
                INSERT INTO desk_business_calendar (tenant_id, time_zone, work_start, work_end, work_days, use_business_hours, updated_at)
                VALUES (?, ?, ?::time, ?::time, ?, ?, NOW())
                ON CONFLICT (tenant_id) DO UPDATE SET time_zone = EXCLUDED.time_zone, work_start = EXCLUDED.work_start,
                    work_end = EXCLUDED.work_end, work_days = EXCLUDED.work_days,
                    use_business_hours = EXCLUDED.use_business_hours, updated_at = NOW()
                """, tenantId.getValue(), zone.getId(), start.toString(), end.toString(), String.join(",", days), req.useBusinessHours());
        jdbc.update("DELETE FROM desk_holidays WHERE tenant_id = ?", tenantId.getValue());
        for (BusinessCalendarDto.Holiday h : holidays.stream().collect(java.util.stream.Collectors.toMap(
                BusinessCalendarDto.Holiday::date, x -> x, (a, b) -> b, java.util.LinkedHashMap::new)).values()) {
            jdbc.update("INSERT INTO desk_holidays (tenant_id, holiday_date, name) VALUES (?, ?, ?)",
                    tenantId.getValue(), java.sql.Date.valueOf(h.date()), h.name().strip());
        }
        auditTrail.record(tenantId, "DESK_CALENDAR_CHANGED", "DESK_SETTINGS", tenantId.getValue(), null,
                Map.of("businessHours", req.useBusinessHours(), "zone", zone.getId(), "holidays", holidays.size()));
        return getBusinessCalendar(tenantId);
    }


    // ── Phase 2b: SLA warnings, history and compliance ───────────────────────

    private static final List<String> CLOCKS = List.of("FIRST_RESPONSE", "RESOLUTION");
    private static final List<String> TARGETS = List.of("ASSIGNEE", "ADMIN");

    /** Records a warning or breach once per ticket, reopening cycle, clock and percent. Returns true only the first time. */
    private boolean recordSlaEvent(DeskTicket t, String clock, String kind, int percent) {
        return jdbc.update("""
                INSERT INTO desk_sla_events (tenant_id, ticket_id, cycle, clock, kind, percent) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (ticket_id, cycle, clock, percent) DO NOTHING
                """, t.getTenantId().getValue(), t.getId(), t.getReopenCount(), clock, kind, percent) > 0;
    }

    private record Rule(UUID tenant, String clock, int percent, String target) {}

    /** Sends the warnings companies have asked for, once per ticket and rule. Called by the hourly sweep. */
    @Transactional
    public void sendSlaWarnings() {
        List<Rule> rules = jdbc.query("SELECT tenant_id, clock, percent, notify_target FROM desk_escalation_rules",
                (rs, i) -> new Rule((UUID) rs.getObject(1), rs.getString(2), rs.getInt(3), rs.getString(4)));
        if (rules == null || rules.isEmpty()) return;
        Instant now = Instant.now();
        rules.stream().collect(java.util.stream.Collectors.groupingBy(Rule::tenant)).forEach((tenantUuid, tenantRules) -> {
            TenantId tenant = TenantId.of(tenantUuid);
            for (DeskTicket t : ticketRepo.findRunningForSla(tenant)) {
                for (Rule r : tenantRules) {
                    Instant due = "RESOLUTION".equals(r.clock()) ? t.getDueAt() : (t.getFirstResponseAt() == null ? t.getFirstResponseDueAt() : null);
                    int elapsed = DeskSlaWarnings.elapsedPercent(t.getCreatedAt(), due, now);
                    if (DeskSlaWarnings.warningDue(elapsed, r.percent()) && recordSlaEvent(t, r.clock(), "WARNING", r.percent())) {
                        notifySlaWarning(t, r);
                    }
                }
            }
        });
    }

    private void notifySlaWarning(DeskTicket t, Rule r) {
        try {
            String to = null;
            if ("ASSIGNEE".equals(r.target()) && t.getAssignedTo() != null) {
                to = jdbc.queryForObject("SELECT email FROM users WHERE id = ? AND tenant_id = ?", String.class,
                        t.getAssignedTo(), t.getTenantId().getValue());
            }
            // A confidential ticket is only ever mailed to its assigned agent, never to the shared company inbox.
            if ((to == null || to.isBlank()) && !t.isRestricted()) {
                to = jdbc.queryForObject("SELECT email FROM tenants WHERE id = ?", String.class, t.getTenantId().getValue());
            }
            if (to == null || to.isBlank()) return;
            String what = "FIRST_RESPONSE".equals(r.clock()) ? "first response" : "resolution";
            emailService.send(to, "SLA warning: " + t.getTicketNumber() + " has used " + r.percent() + "% of its " + what + " time",
                    "<p>Ticket <strong>" + esc(t.getTicketNumber()) + "</strong>: " + esc(t.getSubject()) + "</p>"
                            + "<p>It has used " + r.percent() + "% of its " + what + " time. Priority: <strong>" + esc(t.getPriority()) + "</strong></p>"
                            + "<p><a href=\"" + staffTicketUrl(t) + "\">View ticket</a></p>");
        } catch (Exception e) {
            log.warn("Could not send SLA warning for ticket={}: {}", t.getTicketNumber(), e.getMessage());
        }
    }

    @Transactional(readOnly = true)
    public List<EscalationRuleDto> getEscalationRules(TenantId tenantId) {
        return jdbc.query("SELECT clock, percent, notify_target FROM desk_escalation_rules WHERE tenant_id = ? ORDER BY clock, percent",
                (rs, i) -> new EscalationRuleDto(rs.getString(1), rs.getInt(2), rs.getString(3)), tenantId.getValue());
    }

    /** Replaces the company's warning rules. An empty list turns warnings off. */
    @Transactional
    public List<EscalationRuleDto> updateEscalationRules(TenantId tenantId, List<EscalationRuleDto> rules) {
        if (rules == null || rules.size() > 10) throw bad("A company can have at most 10 warning rules", "DESK_INVALID_INPUT");
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (EscalationRuleDto r : rules) {
            String clock = r.clock() == null ? "" : r.clock().toUpperCase();
            String target = r.notifyTarget() == null ? "" : r.notifyTarget().toUpperCase();
            if (!CLOCKS.contains(clock) || !TARGETS.contains(target) || r.percent() < 1 || r.percent() > 99) {
                throw bad("Each rule needs a clock (FIRST_RESPONSE or RESOLUTION), a percent from 1 to 99 and a target (ASSIGNEE or ADMIN)",
                        "DESK_INVALID_INPUT");
            }
            if (!seen.add(clock + "|" + r.percent())) throw bad("Each clock can have a percentage only once", "DESK_INVALID_INPUT");
        }
        jdbc.update("DELETE FROM desk_escalation_rules WHERE tenant_id = ?", tenantId.getValue());
        for (EscalationRuleDto r : rules) {
            jdbc.update("INSERT INTO desk_escalation_rules (tenant_id, clock, percent, notify_target) VALUES (?, ?, ?, ?)",
                    tenantId.getValue(), r.clock().toUpperCase(), r.percent(), r.notifyTarget().toUpperCase());
        }
        auditTrail.record(tenantId, "DESK_ESCALATION_RULES_CHANGED", "DESK_SETTINGS", tenantId.getValue(), null,
                Map.of("rules", rules.size()));
        return getEscalationRules(tenantId);
    }

    @Transactional(readOnly = true)
    public List<SlaEventDto> getSlaEvents(TenantId tenantId, UUID ticketId) {
        findTicket(tenantId, ticketId);
        return jdbc.query("SELECT clock, kind, percent, created_at FROM desk_sla_events WHERE tenant_id = ? AND ticket_id = ? ORDER BY created_at",
                (rs, i) -> new SlaEventDto(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getTimestamp(4).toInstant()),
                tenantId.getValue(), ticketId);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /** The ticket, if the signed-in person may see it (otherwise "not found"). */
    private DeskTicket findTicket(TenantId tenantId, UUID id) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", id.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        return t;
    }

    private void addSystemComment(UUID ticketId, UUID tenantId, String message) {
        DeskComment comment = DeskComment.create(
                ticketId, tenantId, "System", "SYSTEM", false, message);
        commentRepo.save(comment);
    }

    private void notifyAssignee(DeskTicket ticket, UUID assigneeId) {
        try {
            String email = jdbc.queryForObject(
                    "SELECT email FROM users WHERE id = ? AND tenant_id = ?", String.class, assigneeId, ticket.getTenantId().getValue());
            if (email != null) {
                emailService.send(email,
                        "Ticket assigned to you: " + ticket.getTicketNumber(),
                        "<p>You have been assigned ticket <strong>" + esc(ticket.getTicketNumber())
                                + "</strong>: " + esc(ticket.getSubject()) + "</p>"
                                + "<p>Priority: <strong>" + esc(ticket.getPriority()) + "</strong></p>"
                                + "<p><a href=\"" + staffTicketUrl(ticket) + "\">View ticket</a></p>");
            }
        } catch (Exception e) {
            log.warn("Could not notify assignee: {}", e.getMessage());
        }
    }

    // NEW: same tenant-admin-email lookup pattern already used everywhere
    // else in this codebase for "notify the team" (Marketing, Property,
    // SCM's ScmNotificationService.findAdminEmail all use the identical
    // approach). Fires for every new ticket, INTERNAL or HELPDESK alike —
    // V36's migration comment mentions a future special HandyFlow-admin
    // tenant to route INTERNAL tickets to, but nothing in this codebase
    // implements that yet, so this deliberately keeps to the current,
    // actual architecture: every ticket belongs to exactly one tenant,
    // notify that tenant's own registered contact.
    private void notifyTeamNewTicket(DeskTicket ticket) {
        // A confidential ticket is never announced to the company's shared inbox
        if (ticket.isRestricted()) return;
        try {
            String email = jdbc.queryForObject(
                    "SELECT email FROM tenants WHERE id = ?", String.class, ticket.getTenantId().getValue());
            if (email == null || email.isBlank()) return;
            String channelLabel = "INTERNAL".equals(ticket.getChannel()) ? "Internal issue" : "Customer support";
            emailService.send(email,
                    "New ticket: " + ticket.getTicketNumber() + " — " + oneLine(ticket.getSubject()),
                    "<p>A new " + channelLabel.toLowerCase() + " ticket has been submitted"
                            + ("HELPDESK".equals(ticket.getChannel()) ? " via the customer portal." : ".") + "</p>"
                            + "<p><strong>" + esc(ticket.getTicketNumber()) + "</strong>: " + esc(ticket.getSubject()) + "</p>"
                            + "<p>From: " + esc(ticket.getRequesterName())
                            + (ticket.getRequesterEmail() != null ? " (" + esc(ticket.getRequesterEmail()) + ")" : "") + "<br/>"
                            + "Priority: <strong>" + esc(ticket.getPriority()) + "</strong> &middot; Channel: " + channelLabel + "</p>"
                            + "<p><a href=\"" + staffTicketUrl(ticket) + "\">View ticket</a></p>");
        } catch (Exception e) {
            log.warn("Could not notify team of new ticket={}: {}", ticket.getTicketNumber(), e.getMessage());
        }
    }

    // NEW: same reasoning and lookup patterns already used above — direct
    // assignee notification mirrors notifyAssignee(), team fallback
    // mirrors notifyTeamNewTicket(). Kept as simple, separate try/catch
    // blocks per branch rather than a shared abstraction, matching how
    // the other notify* helpers in this class are already written.
    private void notifyOfCustomerReply(DeskTicket ticket, String replyBody, String customerName) {
        if (ticket.getAssignedTo() != null) {
            try {
                String email = jdbc.queryForObject(
                        "SELECT email FROM users WHERE id = ? AND tenant_id = ?", String.class, ticket.getAssignedTo(), ticket.getTenantId().getValue());
                if (email != null) {
                    emailService.send(email,
                            "Customer replied — " + ticket.getTicketNumber(),
                            "<p><strong>" + esc(customerName) + "</strong> has replied to ticket <strong>"
                                    + esc(ticket.getTicketNumber()) + "</strong>: " + esc(ticket.getSubject()) + "</p>"
                                    + "<blockquote style=\"border-left:3px solid #0D9488;padding-left:12px\">"
                                    + escMultiline(replyBody) + "</blockquote>"
                                    + "<p><a href=\"" + staffTicketUrl(ticket) + "\">View ticket</a></p>");
                }
            } catch (Exception e) {
                log.warn("Could not notify assignee of customer reply on ticket={}: {}",
                        ticket.getTicketNumber(), e.getMessage());
            }
        } else if (!ticket.isRestricted()) { // a confidential ticket is never mailed to the shared company inbox
            try {
                String email = jdbc.queryForObject(
                        "SELECT email FROM tenants WHERE id = ?", String.class, ticket.getTenantId().getValue());
                if (email == null || email.isBlank()) return;
                emailService.send(email,
                        "Customer replied (unassigned) — " + ticket.getTicketNumber(),
                        "<p><strong>" + esc(customerName) + "</strong> has replied to an unassigned ticket <strong>"
                                + esc(ticket.getTicketNumber()) + "</strong>: " + esc(ticket.getSubject()) + "</p>"
                                + "<blockquote style=\"border-left:3px solid #0D9488;padding-left:12px\">"
                                + escMultiline(replyBody) + "</blockquote>"
                                + "<p><a href=\"" + staffTicketUrl(ticket) + "\">View and assign ticket</a></p>");
            } catch (Exception e) {
                log.warn("Could not notify team of customer reply on ticket={}: {}",
                        ticket.getTicketNumber(), e.getMessage());
            }
        }
    }

    /**
     * An email to the requester. When inbound email is set up it carries a reply address, so answering the email answers
     * the ticket; otherwise it is sent as before.
     */
    private void sendToRequester(DeskTicket ticket, String subject, String html) {
        String replyTo = DeskInboundEmail.replyAddress(inboundPrefix, ticket.getPublicToken(), inboundDomain);
        if (replyTo == null) {
            emailService.send(ticket.getRequesterEmail(), subject, html);
        } else {
            emailService.sendMessage(new EmailService.Outgoing(ticket.getRequesterEmail(), subject,
                    html + "<p style=\"color:#64748b;font-size:12px\">You can also reply to this email and your reply will be added to the ticket.</p>",
                    null, null, replyTo, null, null));
        }
    }

    private void notifyRequesterReply(DeskTicket ticket, String reply, String staffName) {
        try {
            String publicUrl = customerTicketUrl(ticket);
            sendToRequester(ticket,
                    "Update on your ticket: " + ticket.getTicketNumber(),
                    "<p>Hi " + esc(ticket.getRequesterName()) + ",</p>"
                            + "<p>" + esc(staffName) + " has replied to your support ticket.</p>"
                            + "<blockquote style=\"border-left:3px solid #0D9488;padding-left:12px\">"
                            + escMultiline(reply) + "</blockquote>"
                            + "<p><a href=\"" + publicUrl + "\">View ticket and reply</a></p>");
        } catch (Exception e) {
            log.warn("Could not notify requester of reply: {}", e.getMessage());
        }
    }

    private void notifyRequesterResolved(DeskTicket ticket) {
        if (ticket.getRequesterEmail() == null) return;
        try {
            String publicUrl = customerTicketUrl(ticket);
            StringBuilder stars = new StringBuilder();
            for (int n = 1; n <= 5; n++) {
                stars.append("<a href=\"").append(publicUrl).append("?rating=").append(n).append("\" style=\"margin-right:8px\">")
                        .append(n).append(n == 1 ? " (poor)" : n == 5 ? " (excellent)" : "").append("</a>");
            }
            sendToRequester(ticket,
                    "Ticket resolved: " + ticket.getTicketNumber(),
                    "<p>Hi " + esc(ticket.getRequesterName()) + ",</p>"
                            + "<p>Your support ticket <strong>" + esc(ticket.getTicketNumber())
                            + "</strong> has been resolved.</p>"
                            + "<p>How did we do? " + stars + "</p>"
                            + "<p>If you're not satisfied with the resolution, you can reopen it:</p>"
                            + "<p><a href=\"" + publicUrl + "\">View and respond to ticket</a></p>");
        } catch (Exception e) {
            log.warn("Could not notify requester of resolution: {}", e.getMessage());
        }
    }

    private TicketResponse toTicketResponse(DeskTicket t, boolean includeComments) {
        String categoryName = t.getCategoryId() != null
                ? fetchCategoryName(t.getCategoryId()) : null;
        String assignedToName = t.getAssignedTo() != null
                ? fetchUserName(t.getAssignedTo()) : null;

        List<DeskCommentResponse> comments = includeComments
                ? commentRepo.findByTicketIdOrderByCreatedAtAsc(t.getId())
                .stream().map(this::toCommentResponse).toList()
                : List.of();

        return new TicketResponse(
                t.getId(), t.getTicketNumber(), t.getChannel(),
                t.getRequesterName(), t.getRequesterEmail(), t.getRequesterPhone(),
                t.getCustomerId(), t.getSubject(), t.getDescription(),
                t.getCategoryId(), categoryName,
                t.getPriority(), t.getStatus(),
                t.getAssignedTo(), assignedToName,
                t.isSlaBreached(), t.getDueAt(),
                t.getFirstResponseAt(), t.getResolvedAt(), t.getClosedAt(),
                t.getPublicToken(), t.getNotes(),
                comments, t.getCreatedAt(), t.getUpdatedAt(),
                t.getTicketType(), t.getImpact(), t.getUrgency(),
                t.isPriorityOverridden(), t.getPriorityOverrideReason(),
                t.getFirstResponseDueAt(), t.isFirstResponseBreached(), t.isSlaBusinessHours(),
                t.getCatalogueItemId(), t.getApprovalStatus(), t.getApprovalComment(), t.getApproverId(),
                t.getParentTicketId(), t.getParentTicketId() == null ? null : fetchTicketNumber(t.getParentTicketId()),
                t.getReopenCount(), t.getTeamId(), t.getTeamId() == null ? null : fetchTeamName(t.getTeamId()),
                t.isRestricted(), t.getRestrictionCategory());
    }

    private DeskCommentResponse toCommentResponse(DeskComment c) {
        return new DeskCommentResponse(c.getId(), c.getAuthorName(),
                c.getAuthorType(), c.isInternal(), c.getBody(), c.getCreatedAt());
    }

    private String fetchTeamName(UUID teamId) {
        try {
            return jdbc.queryForObject("SELECT name FROM desk_teams WHERE id = ?", String.class, teamId);
        } catch (Exception e) { return null; }
    }

    private String fetchTicketNumber(UUID ticketId) {
        try {
            return jdbc.queryForObject("SELECT ticket_number FROM desk_tickets WHERE id = ?", String.class, ticketId);
        } catch (Exception e) { return null; }
    }

    private String fetchCategoryName(UUID categoryId) {
        try {
            return jdbc.queryForObject(
                    "SELECT name FROM desk_categories WHERE id = ?",
                    String.class, categoryId);
        } catch (Exception e) { return null; }
    }

    /** The signed-in user's name for notes such as "uploaded by" (a placeholder when it cannot be found). */
    public String currentUserName(UUID userId) {
        String n = userId == null ? null : fetchUserName(userId);
        return n == null || n.isBlank() ? "Staff" : n;
    }

    private String fetchUserName(UUID userId) {
        try {
            return jdbc.queryForObject(
                    "SELECT first_name || ' ' || last_name FROM users WHERE id = ?",
                    String.class, userId);
        } catch (Exception e) { return null; }
    }
}