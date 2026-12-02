package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskRecordRules;
import za.co.handyflow.platform.desk.domain.model.DeskRecordRules.Facts;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.model.DeskTicketNumbers;
import za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskRecordDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Problems, changes and major incidents. Desk owns these records; tickets are linked to them, never copied into them.
 * New changes and major incidents need the company's tier to include them (reading and finishing existing ones never does).
 */
@Service
@RequiredArgsConstructor
public class DeskRecordService {

    private final JdbcTemplate jdbc;
    private final DeskTicketRepository ticketRepo;
    private final AuditTrailFacade auditTrail;
    private final DeskUsageFacade usage;

    private static final String COLS = "id, kind, number, title, description, status, priority, severity, owner_id, created_by, "
            + "root_cause, workaround, resolution, review, declared_at, change_type, risk, planned_start, planned_end, "
            + "implementation_plan, backout_plan, test_plan, approver_id, approval_status, approval_comment, approved_at, "
            + "outcome_note, resolved_at, closed_at, created_at, updated_at";

    /** One row of desk_records. */
    private record Rec(UUID id, String kind, String number, String title, String description, String status, String priority,
                       String severity, UUID ownerId, UUID createdBy, String rootCause, String workaround, String resolution,
                       String review, Instant declaredAt, String changeType, String risk, Instant plannedStart, Instant plannedEnd,
                       String implementationPlan, String backoutPlan, String testPlan, UUID approverId, String approvalStatus,
                       String approvalComment, Instant approvedAt, String outcomeNote, Instant resolvedAt, Instant closedAt,
                       Instant createdAt, Instant updatedAt) {}

    private static Instant ts(java.sql.Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Timestamp sql(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
    private static HandyFlowException notFound() { return new HandyFlowException("Record not found", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    private Rec map(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Rec(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("number"), rs.getString("title"),
                rs.getString("description"), rs.getString("status"), rs.getString("priority"), rs.getString("severity"),
                rs.getObject("owner_id", UUID.class), rs.getObject("created_by", UUID.class), rs.getString("root_cause"),
                rs.getString("workaround"), rs.getString("resolution"), rs.getString("review"), ts(rs.getTimestamp("declared_at")),
                rs.getString("change_type"), rs.getString("risk"), ts(rs.getTimestamp("planned_start")), ts(rs.getTimestamp("planned_end")),
                rs.getString("implementation_plan"), rs.getString("backout_plan"), rs.getString("test_plan"),
                rs.getObject("approver_id", UUID.class), rs.getString("approval_status"), rs.getString("approval_comment"),
                ts(rs.getTimestamp("approved_at")), rs.getString("outcome_note"), ts(rs.getTimestamp("resolved_at")),
                ts(rs.getTimestamp("closed_at")), ts(rs.getTimestamp("created_at")), ts(rs.getTimestamp("updated_at")));
    }

    private Rec load(TenantId tenantId, UUID id) {
        List<Rec> r = jdbc.query("SELECT " + COLS + " FROM desk_records WHERE id = ? AND tenant_id = ?", this::map, id, tenantId.getValue());
        if (r == null || r.isEmpty()) throw notFound();
        return r.get(0);
    }

    private String userName(UUID id) {
        if (id == null) return null;
        try {
            return jdbc.queryForObject("SELECT first_name || ' ' || last_name FROM users WHERE id = ?", String.class, id);
        } catch (Exception e) { return null; }
    }

    private void requireUser(TenantId tenantId, UUID userId, String code) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) throw bad("That person is not an active member of this company", code);
    }

    // ── Numbers ───────────────────────────────────────────────────────────────

    private String nextNumber(TenantId tenantId, String kind) {
        int year = java.time.ZonedDateTime.now(java.time.ZoneId.of("Africa/Johannesburg")).getYear();
        Long next = jdbc.queryForObject("""
                INSERT INTO desk_record_counters (tenant_id, kind, year, last_value) VALUES (?, ?, ?, 1)
                ON CONFLICT (tenant_id, kind, year) DO UPDATE SET last_value = desk_record_counters.last_value + 1
                RETURNING last_value
                """, Long.class, tenantId.getValue(), kind, year);
        return DeskTicketNumbers.format(DeskRecordRules.prefix(kind), year, next == null ? 1 : next);
    }

    // ── Reading ───────────────────────────────────────────────────────────────

    private long linkCount(UUID recordId) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_record_tickets WHERE record_id = ?", Long.class, recordId);
        return n == null ? 0 : n;
    }

    private Summary summaryOf(Rec r) {
        return new Summary(r.id(), r.kind(), r.number(), r.title(), r.status(), r.priority(), r.severity(), r.ownerId(),
                userName(r.ownerId()), r.changeType(), r.risk(), r.plannedStart(), r.plannedEnd(), r.approvalStatus(),
                linkCount(r.id()), r.createdAt(), r.updatedAt());
    }

    @Transactional(readOnly = true)
    public List<Summary> list(TenantId tenantId, String kind, String status, String text) {
        StringBuilder sql = new StringBuilder("SELECT " + COLS + " FROM desk_records WHERE tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId.getValue()));
        if (kind != null && !kind.isBlank()) { sql.append(" AND kind = ?"); args.add(kind.strip().toUpperCase()); }
        if (status != null && !status.isBlank()) { sql.append(" AND status = ?"); args.add(status.strip().toUpperCase()); }
        if (text != null && !text.isBlank()) {
            String like = "%" + text.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" AND (title ILIKE ? OR number ILIKE ?)");
            args.add(like); args.add(like);
        }
        sql.append(" ORDER BY created_at DESC LIMIT 200");
        List<Rec> r = jdbc.query(sql.toString(), this::map, args.toArray());
        return r == null ? List.of() : r.stream().map(this::summaryOf).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(TenantId tenantId, UUID id, UUID viewerUserId) {
        return detailOf(tenantId, load(tenantId, id), viewerUserId);
    }

    private Detail detailOf(TenantId tenantId, Rec r, UUID viewer) {
        var v = DeskAccess.viewerOrSystem();
        Object[] args = new Object[2 + DeskVisibilitySql.PLACEHOLDERS];
        args[0] = r.id();
        args[1] = tenantId.getValue();
        System.arraycopy(DeskVisibilitySql.args(v.viewAll(), v.confidential(), v.userId()), 0, args, 2, DeskVisibilitySql.PLACEHOLDERS);
        List<LinkedTicket> tickets = jdbc.query("SELECT t.id, t.ticket_number, t.subject, t.status, t.priority FROM desk_record_tickets l "
                        + "JOIN desk_tickets t ON t.id = l.ticket_id WHERE l.record_id = ? AND t.tenant_id = ? AND t.deleted_at IS NULL AND "
                        + DeskVisibilitySql.PREDICATE + " ORDER BY l.linked_at",
                (rs, i) -> new LinkedTicket(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), args);
        if (tickets == null) tickets = List.of();
        long hidden = Math.max(0, linkCount(r.id()) - tickets.size());
        List<Update> updates = jdbc.query("SELECT id, author_name, kind, body, created_at FROM desk_record_updates WHERE record_id = ? ORDER BY created_at",
                (rs, i) -> new Update(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getTimestamp(5).toInstant()), r.id());
        List<String> conflicts = List.of();
        if (DeskRecordRules.CHANGE.equals(r.kind()) && r.plannedStart() != null && r.plannedEnd() != null
                && !DeskRecordRules.isFinished(r.kind(), r.status())) {
            List<String> c = jdbc.queryForList("SELECT number FROM desk_records WHERE tenant_id = ? AND kind = 'CHANGE' AND id <> ? "
                            + "AND status IN ('APPROVED','SCHEDULED','IMPLEMENTING') AND planned_start < ? AND planned_end > ? ORDER BY planned_start",
                    String.class, tenantId.getValue(), r.id(), sql(r.plannedEnd()), sql(r.plannedStart()));
            conflicts = c == null ? List.of() : c;
        }
        boolean canDecide = DeskRecordRules.CHANGE.equals(r.kind()) && "SUBMITTED".equals(r.status()) && "PENDING".equals(r.approvalStatus())
                && viewer != null && viewer.equals(r.approverId()) && !viewer.equals(r.createdBy());
        List<String> next = DeskRecordRules.allowedNext(r.kind(), r.status()).stream().sorted().toList();
        return new Detail(summaryOf(r), r.description(), r.rootCause(), r.workaround(), r.resolution(), r.review(), r.implementationPlan(),
                r.backoutPlan(), r.testPlan(), r.approverId(), userName(r.approverId()), r.approvalComment(), r.approvedAt(),
                r.outcomeNote(), r.declaredAt(), r.resolvedAt(), r.closedAt(), tickets, hidden,
                updates == null ? List.of() : updates, conflicts, next, canDecide,
                DeskRecordRules.CHANGE.equals(r.kind()) && DeskRecordRules.planEditable(r.status()));
    }

    /** The records a ticket belongs to, for people who may see that ticket. */
    @Transactional(readOnly = true)
    public List<RecordRef> forTicket(TenantId tenantId, UUID ticketId) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new za.co.handyflow.platform.shared.ResourceNotFoundException("Ticket", ticketId.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        List<RecordRef> r = jdbc.query("SELECT d.id, d.kind, d.number, d.title, d.status FROM desk_record_tickets l JOIN desk_records d ON d.id = l.record_id "
                        + "WHERE l.ticket_id = ? AND d.tenant_id = ? ORDER BY d.created_at",
                (rs, i) -> new RecordRef(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)),
                ticketId, tenantId.getValue());
        return r == null ? List.of() : r;
    }

    // ── Writing ───────────────────────────────────────────────────────────────

    private void addUpdate(TenantId tenantId, UUID recordId, UUID authorId, String kind, String body) {
        String name = authorId == null ? "System" : userName(authorId);
        jdbc.update("INSERT INTO desk_record_updates (id, record_id, tenant_id, author_id, author_name, kind, body, created_at) "
                        + "VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, ?, NOW())",
                recordId, tenantId.getValue(), authorId, name == null ? "Staff" : name, kind, body);
    }

    private void audit(TenantId tenantId, String action, Rec r, Map<String, Object> after) {
        auditTrail.record(tenantId, action, "DESK_RECORD", r.id(), null, after);
    }

    private String textProblems(String... pairs) {
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String p = DeskRecordRules.textProblem(pairs[i], pairs[i + 1], DeskRecordRules.MAX_TEXT);
            if (p != null) return p;
        }
        return null;
    }

    @Transactional
    public Detail create(TenantId tenantId, UUID userId, CreateRequest req) {
        if (req == null) throw bad("Nothing to create", "DESK_INVALID_INPUT");
        String kind = req.kind() == null ? "" : req.kind().strip().toUpperCase();
        String problem = DeskRecordRules.detailsProblem(kind, req.title(), req.description(), req.priority(), req.severity());
        if (problem == null) problem = textProblems("The implementation plan", req.implementationPlan(), "The back-out plan", req.backoutPlan(), "The test plan", req.testPlan());
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        if (DeskRecordRules.CHANGE.equals(kind)) usage.requireFeature(tenantId, DeskUsageFacade.FEATURE_CHANGE_MANAGEMENT);
        if (DeskRecordRules.MAJOR_INCIDENT.equals(kind)) usage.requireFeature(tenantId, DeskUsageFacade.FEATURE_MAJOR_INCIDENT);
        if (req.ownerId() != null) requireUser(tenantId, req.ownerId(), "DESK_ASSIGNEE_INVALID");
        if (req.approverId() != null) requireUser(tenantId, req.approverId(), "DESK_APPROVER_INVALID");
        if (DeskRecordRules.CHANGE.equals(kind)) {
            if (req.changeType() != null && !DeskRecordRules.CHANGE_TYPES.contains(req.changeType().strip().toUpperCase())) throw bad("Choose the change type: standard, normal or emergency.", "DESK_INVALID_INPUT");
            if (req.risk() != null && !DeskRecordRules.RISKS.contains(req.risk().strip().toUpperCase())) throw bad("Choose the risk: low, medium or high.", "DESK_INVALID_INPUT");
            if (req.plannedStart() != null && req.plannedEnd() != null && !req.plannedEnd().isAfter(req.plannedStart())) throw bad("The planned end must be after the planned start.", "DESK_INVALID_INPUT");
        }
        List<UUID> ticketIds = req.ticketIds() == null ? List.of() : req.ticketIds().stream().distinct().toList();
        if (ticketIds.size() > DeskRecordRules.MAX_LINKS) throw bad("At most " + DeskRecordRules.MAX_LINKS + " tickets can be linked.", "DESK_INVALID_INPUT");

        String number = nextNumber(tenantId, kind);
        UUID id = UUID.randomUUID();
        boolean change = DeskRecordRules.CHANGE.equals(kind), incident = DeskRecordRules.MAJOR_INCIDENT.equals(kind);
        jdbc.update("INSERT INTO desk_records (id, tenant_id, kind, number, title, description, status, priority, severity, owner_id, created_by, "
                        + "declared_at, change_type, risk, planned_start, planned_end, implementation_plan, backout_plan, test_plan, approver_id, created_at, updated_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,NOW(),NOW())",
                id, tenantId.getValue(), kind, number, req.title().strip(), clean(req.description()), DeskRecordRules.initialStatus(kind),
                req.priority() == null || req.priority().isBlank() ? "NORMAL" : req.priority().strip().toUpperCase(),
                incident ? req.severity().strip().toUpperCase() : null, req.ownerId(), userId,
                incident ? Timestamp.from(Instant.now()) : null,
                change ? (req.changeType() == null ? "NORMAL" : req.changeType().strip().toUpperCase()) : null,
                change ? (req.risk() == null ? "MEDIUM" : req.risk().strip().toUpperCase()) : null,
                change ? sql(req.plannedStart()) : null, change ? sql(req.plannedEnd()) : null,
                change ? clean(req.implementationPlan()) : null, change ? clean(req.backoutPlan()) : null, change ? clean(req.testPlan()) : null,
                change ? req.approverId() : null);
        addUpdate(tenantId, id, userId, "SYSTEM", DeskRecordRules.label(kind) + " " + number + (incident ? " declared" : " created"));
        for (UUID t : ticketIds) linkInternal(tenantId, id, userId, t.toString(), null);
        Rec r = load(tenantId, id);
        audit(tenantId, "DESK_RECORD_CREATED", r, Map.of("number", number, "kind", kind));
        return detailOf(tenantId, r, userId);
    }

    @Transactional
    public Detail update(TenantId tenantId, UUID id, UUID userId, UpdateRequest req) {
        Rec r = load(tenantId, id);
        if (DeskRecordRules.isFinished(r.kind(), r.status())) {
            throw new HandyFlowException("A finished record cannot be edited", HttpStatus.CONFLICT, "DESK_RECORD_CLOSED");
        }
        String title = req.title() != null ? req.title() : r.title();
        String priority = req.priority() != null ? req.priority() : r.priority();
        String severity = req.severity() != null ? req.severity() : r.severity();
        String problem = DeskRecordRules.detailsProblem(r.kind(), title, req.description(), priority, severity);
        if (problem == null) problem = textProblems("The root cause", req.rootCause(), "The workaround", req.workaround(), "The resolution", req.resolution(),
                "The review", req.review(), "The implementation plan", req.implementationPlan(), "The back-out plan", req.backoutPlan(), "The test plan", req.testPlan());
        if (problem != null) throw bad(problem, "DESK_INVALID_INPUT");
        boolean planTouched = req.changeType() != null || req.risk() != null || req.plannedStart() != null || req.plannedEnd() != null
                || req.implementationPlan() != null || req.backoutPlan() != null || req.testPlan() != null || req.approverId() != null;
        if (planTouched && !DeskRecordRules.CHANGE.equals(r.kind())) throw bad("Those fields only apply to a change.", "DESK_INVALID_INPUT");
        if (planTouched && !DeskRecordRules.planEditable(r.status())) {
            throw new HandyFlowException("The plan of a change can only be edited while it is a draft or has been sent back", HttpStatus.CONFLICT, "DESK_RECORD_LOCKED");
        }
        if ((req.rootCause() != null || req.workaround() != null) && !DeskRecordRules.PROBLEM.equals(r.kind())) throw bad("The root cause and workaround only apply to a problem.", "DESK_INVALID_INPUT");
        if ((req.review() != null) && !DeskRecordRules.MAJOR_INCIDENT.equals(r.kind())) throw bad("The review only applies to a major incident.", "DESK_INVALID_INPUT");
        if (req.resolution() != null && DeskRecordRules.CHANGE.equals(r.kind())) throw bad("A change has no resolution; use the outcome note when it finishes.", "DESK_INVALID_INPUT");
        if (req.ownerId() != null) requireUser(tenantId, req.ownerId(), "DESK_ASSIGNEE_INVALID");
        if (req.approverId() != null) requireUser(tenantId, req.approverId(), "DESK_APPROVER_INVALID");
        String changeType = req.changeType() != null ? req.changeType().strip().toUpperCase() : r.changeType();
        String risk = req.risk() != null ? req.risk().strip().toUpperCase() : r.risk();
        if (DeskRecordRules.CHANGE.equals(r.kind())) {
            if (changeType != null && !DeskRecordRules.CHANGE_TYPES.contains(changeType)) throw bad("Choose the change type: standard, normal or emergency.", "DESK_INVALID_INPUT");
            if (risk != null && !DeskRecordRules.RISKS.contains(risk)) throw bad("Choose the risk: low, medium or high.", "DESK_INVALID_INPUT");
        }
        Instant start = req.plannedStart() != null ? req.plannedStart() : r.plannedStart();
        Instant end = req.plannedEnd() != null ? req.plannedEnd() : r.plannedEnd();
        if (start != null && end != null && !end.isAfter(start)) throw bad("The planned end must be after the planned start.", "DESK_INVALID_INPUT");
        jdbc.update("UPDATE desk_records SET title = ?, description = ?, priority = ?, severity = ?, owner_id = ?, root_cause = ?, workaround = ?, "
                        + "resolution = ?, review = ?, change_type = ?, risk = ?, planned_start = ?, planned_end = ?, implementation_plan = ?, "
                        + "backout_plan = ?, test_plan = ?, approver_id = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                title.strip(), req.description() != null ? clean(req.description()) : r.description(), priority.strip().toUpperCase(),
                severity == null ? null : severity.strip().toUpperCase(), req.ownerId() != null ? req.ownerId() : r.ownerId(),
                req.rootCause() != null ? clean(req.rootCause()) : r.rootCause(), req.workaround() != null ? clean(req.workaround()) : r.workaround(),
                req.resolution() != null ? clean(req.resolution()) : r.resolution(), req.review() != null ? clean(req.review()) : r.review(),
                changeType, risk, sql(start), sql(end),
                req.implementationPlan() != null ? clean(req.implementationPlan()) : r.implementationPlan(),
                req.backoutPlan() != null ? clean(req.backoutPlan()) : r.backoutPlan(),
                req.testPlan() != null ? clean(req.testPlan()) : r.testPlan(),
                req.approverId() != null ? req.approverId() : r.approverId(), id, tenantId.getValue());
        addUpdate(tenantId, id, userId, "SYSTEM", "Details updated");
        Rec after = load(tenantId, id);
        audit(tenantId, "DESK_RECORD_UPDATED", after, Map.of("number", after.number()));
        return detailOf(tenantId, after, userId);
    }

    @Transactional
    public Detail transition(TenantId tenantId, UUID id, UUID userId, TransitionRequest req) {
        Rec r = load(tenantId, id);
        String to = req == null || req.status() == null ? "" : req.status().strip().toUpperCase();
        String note = req == null ? null : clean(req.note());
        if (note != null && note.length() > DeskRecordRules.MAX_NOTE) throw bad("The note is too long.", "DESK_INVALID_INPUT");
        Facts f = new Facts(r.rootCause(), r.workaround(), r.resolution(), r.review(), note, r.changeType(), r.risk(), r.plannedStart(),
                r.plannedEnd(), r.implementationPlan(), r.backoutPlan(), r.testPlan(), r.approverId(), r.createdBy());
        String problem = DeskRecordRules.transitionProblem(r.kind(), r.status(), to, f);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "DESK_RECORD_TRANSITION");
        String target = to;
        String approval = r.approvalStatus(), approvalComment = r.approvalComment();
        boolean approvedNow = false;
        if (DeskRecordRules.CHANGE.equals(r.kind()) && "SUBMITTED".equals(to)) {
            if (f.approverId() != null) requireUser(tenantId, f.approverId(), "DESK_APPROVER_INVALID");
            target = DeskRecordRules.statusAfterSubmit(r.changeType());
            approval = "APPROVED".equals(target) ? "APPROVED" : "PENDING";
            approvalComment = "APPROVED".equals(target) ? "Standard change: pre-approved" : null;
            approvedNow = "APPROVED".equals(target);
        }
        if (DeskRecordRules.CHANGE.equals(r.kind()) && "DRAFT".equals(to)) { approval = "NOT_REQUIRED"; approvalComment = null; }
        if (DeskRecordRules.CHANGE.equals(r.kind()) && "CANCELLED".equals(to) && "PENDING".equals(approval)) approval = "NOT_REQUIRED";
        int n = jdbc.update("UPDATE desk_records SET status = ?, approval_status = ?, approval_comment = ?, "
                        + "approved_at = CASE WHEN ? THEN NOW() ELSE approved_at END, "
                        + "outcome_note = CASE WHEN ? IN ('FAILED','CANCELLED','COMPLETED') THEN COALESCE(?, outcome_note) ELSE outcome_note END, "
                        + "resolved_at = CASE WHEN ? = 'RESOLVED' THEN NOW() WHEN ? = 'INVESTIGATING' THEN NULL ELSE resolved_at END, "
                        + "closed_at = CASE WHEN ? = 'CLOSED' THEN NOW() ELSE closed_at END, updated_at = NOW() "
                        + "WHERE id = ? AND tenant_id = ? AND status = ?",
                target, approval, approvalComment, approvedNow, target, note, target, target, target, id, tenantId.getValue(), r.status());
        if (n == 0) throw new HandyFlowException("Someone else changed this record. Reload and try again.", HttpStatus.CONFLICT, "DESK_RECORD_CONFLICT");
        addUpdate(tenantId, id, userId, "STATUS", r.status() + " to " + target + (note == null ? "" : ": " + note));
        Rec after = load(tenantId, id);
        audit(tenantId, "DESK_RECORD_STATUS_CHANGED", after, Map.of("number", after.number(), "from", r.status(), "to", target));
        return detailOf(tenantId, after, userId);
    }

    /** The named approver approves or rejects a submitted change. Nobody else can, including whoever raised it. */
    @Transactional
    public Detail decide(TenantId tenantId, UUID id, UUID userId, DecisionRequest req) {
        Rec r = load(tenantId, id);
        if (!DeskRecordRules.CHANGE.equals(r.kind()) || !"SUBMITTED".equals(r.status()) || !"PENDING".equals(r.approvalStatus())) {
            throw new HandyFlowException("This change is not waiting for approval", HttpStatus.CONFLICT, "DESK_RECORD_TRANSITION");
        }
        if (userId == null || !userId.equals(r.approverId()) || userId.equals(r.createdBy())) {
            throw new HandyFlowException("Only the named approver can decide this change", HttpStatus.FORBIDDEN, "DESK_APPROVAL_FORBIDDEN");
        }
        String comment = req == null ? null : clean(req.comment());
        if (comment != null && comment.length() > 500) throw bad("The comment can be at most 500 characters.", "DESK_INVALID_INPUT");
        boolean approve = req != null && req.approve();
        if (!approve && comment == null) throw bad("Say why the change is being rejected.", "DESK_INVALID_INPUT");
        int n = jdbc.update("UPDATE desk_records SET status = ?, approval_status = ?, approval_comment = ?, approved_at = NOW(), updated_at = NOW() "
                        + "WHERE id = ? AND tenant_id = ? AND status = 'SUBMITTED'",
                approve ? "APPROVED" : "REJECTED", approve ? "APPROVED" : "REJECTED", comment, id, tenantId.getValue());
        if (n == 0) throw new HandyFlowException("Someone else changed this record. Reload and try again.", HttpStatus.CONFLICT, "DESK_RECORD_CONFLICT");
        addUpdate(tenantId, id, userId, "STATUS", (approve ? "Approved" : "Rejected") + (comment == null ? "" : ": " + comment));
        Rec after = load(tenantId, id);
        audit(tenantId, "DESK_RECORD_APPROVAL", after, Map.of("number", after.number(), "approved", approve));
        return detailOf(tenantId, after, userId);
    }

    @Transactional
    public Detail addNote(TenantId tenantId, UUID id, UUID userId, NoteRequest req) {
        Rec r = load(tenantId, id);
        String body = req == null ? null : clean(req.body());
        if (body == null || body.length() > DeskRecordRules.MAX_TEXT) throw bad("A note needs text of up to " + DeskRecordRules.MAX_TEXT + " characters.", "DESK_INVALID_INPUT");
        addUpdate(tenantId, id, userId, "NOTE", body);
        jdbc.update("UPDATE desk_records SET updated_at = NOW() WHERE id = ? AND tenant_id = ?", id, tenantId.getValue());
        return detailOf(tenantId, r, userId);
    }

    // ── Linked tickets ────────────────────────────────────────────────────────

    private void linkInternal(TenantId tenantId, UUID recordId, UUID userId, String idOrNumber, UUID ticketId) {
        UUID tid = ticketId;
        if (tid == null) {
            List<UUID> found = jdbc.query("SELECT id FROM desk_tickets WHERE tenant_id = ? AND deleted_at IS NULL AND (id::text = ? OR UPPER(ticket_number) = UPPER(?))",
                    (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), idOrNumber, idOrNumber);
            if (found == null || found.isEmpty()) throw new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
            tid = found.get(0);
        }
        DeskTicket t = ticketRepo.findByIdAndTenantId(tid, tenantId).orElseThrow(() -> new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        // Someone who cannot see a ticket cannot link it, and a confidential ticket never appears in a record others can read
        if (!DeskAccess.canSee(jdbc, t)) throw new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        if (t.isRestricted()) throw new HandyFlowException("A confidential ticket cannot be linked to a record", HttpStatus.CONFLICT, "DESK_RECORD_CONFIDENTIAL_TICKET");
        if (linkCount(recordId) >= DeskRecordRules.MAX_LINKS) throw bad("At most " + DeskRecordRules.MAX_LINKS + " tickets can be linked.", "DESK_INVALID_INPUT");
        int added = jdbc.update("INSERT INTO desk_record_tickets (record_id, ticket_id, tenant_id, linked_by, linked_at) VALUES (?, ?, ?, ?, NOW()) ON CONFLICT DO NOTHING",
                recordId, tid, tenantId.getValue(), userId);
        if (added > 0) addUpdate(tenantId, recordId, userId, "SYSTEM", "Linked ticket " + t.getTicketNumber());
    }

    @Transactional
    public Detail link(TenantId tenantId, UUID id, UUID userId, LinkRequest req) {
        Rec r = load(tenantId, id);
        if (req == null || (req.ticketId() == null && (req.ticketNumber() == null || req.ticketNumber().isBlank()))) {
            throw bad("Give the ticket number to link.", "DESK_INVALID_INPUT");
        }
        linkInternal(tenantId, id, userId, req.ticketNumber() == null ? "" : req.ticketNumber().strip(), req.ticketId());
        return detailOf(tenantId, r, userId);
    }

    @Transactional
    public Detail unlink(TenantId tenantId, UUID id, UUID userId, UUID ticketId) {
        Rec r = load(tenantId, id);
        int n = jdbc.update("DELETE FROM desk_record_tickets WHERE record_id = ? AND ticket_id = ? AND tenant_id = ?", id, ticketId, tenantId.getValue());
        if (n > 0) addUpdate(tenantId, id, userId, "SYSTEM", "Unlinked a ticket");
        return detailOf(tenantId, r, userId);
    }
}
