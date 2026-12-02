package za.co.handyflow.platform.desk.application.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.*;
import za.co.handyflow.platform.desk.domain.repository.DeskCommentRepository;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.*;
import za.co.handyflow.platform.shared.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Service catalogue: items with a small form and an optional approval, and the requests raised from them.
 * A request is an ordinary Desk ticket (type, impact, urgency and category come from the item), so the
 * queue, SLA clocks, emails and reports all work unchanged. Plain SQL is used for the catalogue tables.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeskCatalogueService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<DeskCatalogueForm.Field>> FIELD_LIST = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final DeskService deskService;
    private final DeskTicketRepository ticketRepo;
    private final DeskCommentRepository commentRepo;
    private final EmailService emailService;
    private final AuditTrailFacade auditTrail;

    @Value("${app.frontend.url:https://app.handyflow.co.za}")
    private String frontendUrl = "https://app.handyflow.co.za";

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }

    private static String esc(String v) { return v == null ? "" : HtmlUtils.htmlEscape(v); }

    // ── Items ─────────────────────────────────────────────────────────────────

    private record Item(UUID id, UUID tenant, String name, String description, UUID categoryId, String ticketType,
                        String impact, String urgency, String formJson, boolean requiresApproval, UUID approverId,
                        boolean portalVisible, boolean active, int sortOrder) {}

    private static final String ITEM_COLS = "id, tenant_id, name, description, category_id, ticket_type, impact, urgency, "
            + "form_json, requires_approval, approver_id, portal_visible, active, sort_order";

    private static Item mapItem(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class), rs.getString("name"),
                rs.getString("description"), rs.getObject("category_id", UUID.class), rs.getString("ticket_type"),
                rs.getString("impact"), rs.getString("urgency"), rs.getString("form_json"),
                rs.getBoolean("requires_approval"), rs.getObject("approver_id", UUID.class),
                rs.getBoolean("portal_visible"), rs.getBoolean("active"), rs.getInt("sort_order"));
    }

    private static List<DeskCatalogueForm.Field> parseForm(String json) {
        try {
            List<DeskCatalogueForm.Field> f = JSON.readValue(json == null || json.isBlank() ? "[]" : json, FIELD_LIST);
            return f == null ? List.of() : f;
        } catch (Exception e) {
            log.warn("Unreadable catalogue form: {}", e.getMessage());
            return List.of();
        }
    }

    private String userName(UUID id) {
        if (id == null) return null;
        try {
            return jdbc.queryForObject("SELECT first_name || ' ' || last_name FROM users WHERE id = ?", String.class, id);
        } catch (Exception e) { return null; }
    }

    private CatalogueItemDto toDto(Item it) {
        return new CatalogueItemDto(it.id(), it.name(), it.description(), it.categoryId(), it.ticketType(), it.impact(),
                it.urgency(), parseForm(it.formJson()), it.requiresApproval(), it.approverId(), userName(it.approverId()),
                it.portalVisible(), it.active(), it.sortOrder());
    }

    @Transactional(readOnly = true)
    public List<CatalogueItemDto> listItems(TenantId tenantId, boolean includeInactive) {
        String sql = "SELECT " + ITEM_COLS + " FROM desk_catalogue_items WHERE tenant_id = ? "
                + (includeInactive ? "" : "AND active = TRUE ") + "ORDER BY sort_order, name";
        return jdbc.query(sql, DeskCatalogueService::mapItem, tenantId.getValue()).stream().map(this::toDto).toList();
    }

    private Item loadItem(TenantId tenantId, UUID id) {
        try {
            return jdbc.queryForObject("SELECT " + ITEM_COLS + " FROM desk_catalogue_items WHERE id = ? AND tenant_id = ?",
                    DeskCatalogueService::mapItem, id, tenantId.getValue());
        } catch (EmptyResultDataAccessException e) {
            throw new HandyFlowException("Catalogue item not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    @Transactional
    public CatalogueItemDto saveItem(TenantId tenantId, UUID id, CatalogueItemRequest req) {
        String type = req.ticketType() == null || req.ticketType().isBlank() ? "SERVICE_REQUEST" : req.ticketType().toUpperCase();
        String profile = profileOf(tenantId);
        if (!DeskProfiles.isTypeAllowed(profile, type)) {
            throw bad("Ticket type " + type + " is not offered by this company's Desk profile", "DESK_TYPE_NOT_ALLOWED");
        }
        String impact = level(req.impact()), urgency = level(req.urgency());
        List<DeskCatalogueForm.Field> form = req.form() == null ? List.of() : req.form().stream()
                .map(f -> f == null ? null : new DeskCatalogueForm.Field(f.key(), f.label() == null ? null : f.label().strip(), f.type(),
                        f.required(), f.options() == null ? null : f.options().stream().map(o -> o == null ? null : o.strip()).toList()))
                .toList();
        String formError = DeskCatalogueForm.definitionError(form);
        if (formError != null) throw bad(formError, "DESK_INVALID_FORM");
        if (req.requiresApproval() && req.approverId() == null) {
            throw bad("Choose who approves requests for this item", "DESK_APPROVER_REQUIRED");
        }
        if (req.approverId() != null) requireUser(tenantId, req.approverId());
        if (req.categoryId() != null) {
            Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_categories WHERE id = ? AND tenant_id = ?",
                    Integer.class, req.categoryId(), tenantId.getValue());
            if (n == null || n == 0) throw bad("Category not found", "DESK_CATEGORY_INVALID");
        }
        String formJson;
        try { formJson = JSON.writeValueAsString(form); } catch (Exception e) { throw bad("The form could not be saved", "DESK_INVALID_FORM"); }
        String description = req.description() == null || req.description().isBlank() ? null : req.description().strip();
        UUID approver = req.requiresApproval() ? req.approverId() : null;
        boolean active = req.active() == null || req.active();
        int sort = req.sortOrder() == null ? 0 : req.sortOrder();
        UUID itemId = id;
        if (id == null) {
            itemId = UUID.randomUUID();
            jdbc.update("INSERT INTO desk_catalogue_items (id, tenant_id, name, description, category_id, ticket_type, impact, urgency, "
                            + "form_json, requires_approval, approver_id, portal_visible, active, sort_order) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    itemId, tenantId.getValue(), req.name().strip(), description, req.categoryId(), type, impact, urgency,
                    formJson, req.requiresApproval(), approver, req.portalVisible(), active, sort);
        } else {
            loadItem(tenantId, id);
            jdbc.update("UPDATE desk_catalogue_items SET name = ?, description = ?, category_id = ?, ticket_type = ?, impact = ?, "
                            + "urgency = ?, form_json = ?, requires_approval = ?, approver_id = ?, portal_visible = ?, active = ?, "
                            + "sort_order = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                    req.name().strip(), description, req.categoryId(), type, impact, urgency, formJson, req.requiresApproval(),
                    approver, req.portalVisible(), active, sort, id, tenantId.getValue());
        }
        auditTrail.record(tenantId, id == null ? "DESK_CATALOGUE_ITEM_CREATED" : "DESK_CATALOGUE_ITEM_CHANGED",
                "DESK_CATALOGUE_ITEM", itemId, null,
                Map.of("name", req.name().strip(), "requiresApproval", req.requiresApproval(),
                        "portalVisible", req.portalVisible(), "active", active));
        return toDto(loadItem(tenantId, itemId));
    }

    private static String level(String v) {
        String l = v == null || v.isBlank() ? "MEDIUM" : v.toUpperCase();
        if (!DeskPriorityMatrix.LEVELS.contains(l)) throw bad("Impact and urgency must be LOW, MEDIUM or HIGH", "DESK_INVALID_INPUT");
        return l;
    }

    private String profileOf(TenantId tenantId) {
        List<String> r = jdbc.queryForList("SELECT operating_profile FROM desk_settings WHERE tenant_id = ?",
                String.class, tenantId.getValue());
        return r == null || r.isEmpty() ? DeskProfiles.BUSINESS_HELPDESK : r.get(0);
    }

    private void requireUser(TenantId tenantId, UUID userId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) throw bad("That user is not an active member of this company", "DESK_APPROVER_INVALID");
    }

    // ── Portal listing ────────────────────────────────────────────────────────

    private TenantId tenantBySlug(String slug) {
        try {
            String id = jdbc.queryForObject("SELECT id::text FROM tenants WHERE slug = ?", String.class, slug);
            return TenantId.of(id);
        } catch (EmptyResultDataAccessException e) {
            throw new HandyFlowException("Company not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
    }

    @Transactional(readOnly = true)
    public List<PortalCatalogueItemDto> portalItems(String slug) {
        TenantId tenantId = tenantBySlug(slug);
        return jdbc.query("SELECT " + ITEM_COLS + " FROM desk_catalogue_items WHERE tenant_id = ? AND active = TRUE "
                        + "AND portal_visible = TRUE ORDER BY sort_order, name", DeskCatalogueService::mapItem, tenantId.getValue())
                .stream().map(it -> new PortalCatalogueItemDto(it.id(), it.name(), it.description(), it.requiresApproval(),
                        parseForm(it.formJson()))).toList();
    }

    // ── Requests ──────────────────────────────────────────────────────────────

    @Transactional
    public TicketResponse requestAsStaff(TenantId tenantId, UUID createdBy, UUID itemId, CatalogueRequestBody body) {
        Item item = loadItem(tenantId, itemId);
        if (!item.active()) throw new HandyFlowException("Catalogue item not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        UUID ticketId = raise(tenantId, createdBy, item, body, false);
        return deskService.getTicket(tenantId, ticketId);
    }

    @Transactional
    public PortalRequestReceipt requestFromPortal(String slug, UUID itemId, CatalogueRequestBody body) {
        TenantId tenantId = tenantBySlug(slug);
        Item item = loadItem(tenantId, itemId);
        if (!item.active() || !item.portalVisible()) {
            throw new HandyFlowException("Catalogue item not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        }
        UUID ticketId = raise(tenantId, null, item, body, true);
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId).orElseThrow();
        return new PortalRequestReceipt(t.getTicketNumber(), t.getPublicToken(), t.isAwaitingApproval());
    }

    private UUID raise(TenantId tenantId, UUID createdBy, Item item, CatalogueRequestBody body, boolean anonymous) {
        List<DeskCatalogueForm.Field> fields = parseForm(item.formJson());
        String problem = DeskCatalogueForm.answerError(fields, body.answers());
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        Map<String, String> answers = DeskCatalogueForm.cleaned(fields, body.answers());
        String detail = DeskCatalogueForm.describe(fields, answers);
        String description = "Request: " + item.name() + (detail.isEmpty() ? "" : "\n\n" + detail);

        CreateTicketRequest base = new CreateTicketRequest("HELPDESK", body.requesterName(), body.requesterEmail(),
                body.requesterPhone(), null, item.name(), description, item.categoryId(), "NORMAL", null);
        // The anonymous caller's contact details are checked exactly as for an ordinary portal ticket.
        CreateTicketRequest clean = PublicTicketIntake.sanitise(base);
        CreateTicketRequest req = new CreateTicketRequest(clean.channel(), clean.requesterName(), clean.requesterEmail(),
                clean.requesterPhone(), null, clean.subject(), clean.description(), item.categoryId(), null, null,
                item.ticketType(), item.impact(), item.urgency(), null);
        TicketResponse created = anonymous
                ? deskService.createPublicTicket(tenantId, req)
                : deskService.createTicket(tenantId, createdBy, req);

        DeskTicket ticket = ticketRepo.findByIdAndTenantId(created.id(), tenantId).orElseThrow();
        UUID approver = item.requiresApproval() ? item.approverId() : null;
        ticket.fromCatalogue(item.id(), approver);
        ticketRepo.save(ticket);
        if (approver != null) {
            commentRepo.save(DeskComment.create(ticket.getId(), tenantId.getValue(), "System", "SYSTEM", false,
                    "Waiting for approval by " + (userName(approver) == null ? "the approver" : userName(approver))));
            notifyApprover(ticket, approver);
        }
        return ticket.getId();
    }

    private void notifyApprover(DeskTicket t, UUID approverId) {
        try {
            String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ? AND tenant_id = ?", String.class,
                    approverId, t.getTenantId().getValue());
            if (email == null) return;
            String link = esc(frontendUrl.replaceAll("/+$", "") + "/desk/approvals");
            emailService.send(email, "Approval needed: " + t.getTicketNumber(),
                    "<p>A request needs your approval: <strong>" + esc(t.getTicketNumber()) + "</strong> - " + esc(t.getSubject()) + "</p>"
                            + "<p>Requested by " + esc(t.getRequesterName()) + "</p>"
                            + "<p><a href=\"" + link + "\">Review and decide</a></p>");
        } catch (Exception e) {
            log.warn("Could not notify approver: {}", e.getMessage());
        }
    }

    // ── Approval ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<ApprovalQueueItem> approvalQueue(TenantId tenantId, UUID userId, boolean isAdmin) {
        String sql = "SELECT t.id, t.ticket_number, t.subject, t.requester_name, c.name, t.created_at FROM desk_tickets t "
                + "LEFT JOIN desk_catalogue_items c ON c.id = t.catalogue_item_id "
                + "WHERE t.tenant_id = ? AND t.approval_status = 'PENDING' AND t.deleted_at IS NULL "
                + (isAdmin ? "" : "AND t.approver_id = ? ") + "ORDER BY t.created_at LIMIT 100";
        Object[] args = isAdmin ? new Object[]{tenantId.getValue()} : new Object[]{tenantId.getValue(), userId};
        return jdbc.query(sql, (rs, i) -> new ApprovalQueueItem(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant()), args);
    }

    @Transactional
    public TicketResponse decide(TenantId tenantId, UUID ticketId, UUID deciderId, boolean isAdmin, ApprovalDecisionRequest req) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        if (!t.isAwaitingApproval()) {
            throw new HandyFlowException("This ticket is not waiting for approval", HttpStatus.CONFLICT, "DESK_NO_APPROVAL_PENDING");
        }
        if (!isAdmin && (deciderId == null || !deciderId.equals(t.getApproverId()))) {
            throw new HandyFlowException("Only the named approver or a Desk administrator can decide this request",
                    HttpStatus.FORBIDDEN, "DESK_NOT_APPROVER");
        }
        if (deciderId != null && deciderId.equals(t.getCreatedBy())) {
            throw new HandyFlowException("You cannot approve a request you raised yourself", HttpStatus.CONFLICT, "DESK_SELF_APPROVAL");
        }
        boolean approve = Boolean.TRUE.equals(req.approve());
        String comment = req.comment() == null ? null : req.comment().strip();
        if (comment != null && comment.isEmpty()) comment = null;
        if (!approve && comment == null) throw bad("Give a reason when declining a request", "DESK_APPROVAL_COMMENT_REQUIRED");
        t.decideApproval(approve, deciderId, comment);
        ticketRepo.save(t);
        String who = userName(deciderId) == null ? "the approver" : userName(deciderId);
        commentRepo.save(DeskComment.create(t.getId(), tenantId.getValue(), "System", "SYSTEM", false,
                (approve ? "Approved by " : "Declined by ") + who + (comment == null ? "" : ": " + comment)));
        auditTrail.record(tenantId, approve ? "DESK_APPROVAL_APPROVED" : "DESK_APPROVAL_REJECTED", "DESK_TICKET", t.getId(),
                Map.of("approvalStatus", "PENDING"), Map.of("approvalStatus", t.getApprovalStatus(), "ticketNumber", t.getTicketNumber()));
        notifyRequester(t, approve, comment);
        return deskService.getTicket(tenantId, ticketId);
    }

    private void notifyRequester(DeskTicket t, boolean approved, String comment) {
        try {
            if (t.getRequesterEmail() == null || t.getRequesterEmail().isBlank()) return;
            String link = esc(frontendUrl.replaceAll("/+$", "") + "/support/" + t.getPublicToken());
            emailService.send(t.getRequesterEmail(),
                    (approved ? "Your request was approved: " : "Your request was declined: ") + t.getTicketNumber(),
                    "<p>Your request <strong>" + esc(t.getTicketNumber()) + "</strong> (" + esc(t.getSubject()) + ") was "
                            + (approved ? "approved and will now be worked on." : "declined.") + "</p>"
                            + (comment == null ? "" : "<p>" + esc(comment) + "</p>")
                            + "<p><a href=\"" + link + "\">View your request</a></p>");
        } catch (Exception e) {
            log.warn("Could not notify requester: {}", e.getMessage());
        }
    }
}
