package za.co.handyflow.platform.desk.application.internal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Action;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Conditions;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.TicketFacts;
import za.co.handyflow.platform.desk.dto.DeskAddCommentRequest;
import za.co.handyflow.platform.desk.dto.DeskAutomationDtos.*;
import za.co.handyflow.platform.desk.dto.UpdateTicketRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

/**
 * Desk automation. Rules are managed here; they run after the event is committed (see {@link DeskAutomationListener}), one
 * rule at a time in its own transaction, so one broken rule cannot stop the others or the ticket itself. Rules never touch
 * confidential or closed tickets, and what a rule does never starts another rule (only the three events start rules).
 * Creating and switching on rules needs the plan's advanced automation; rules already saved keep running only while the
 * plan still includes it.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeskAutomationService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Action>> ACTION_LIST = new TypeReference<>() {};
    private static final String COLS = "id, name, active, sort_order, trigger_event, cond_channel, cond_type, cond_priority, cond_category, "
            + "cond_text, cond_status, actions, updated_at";

    private final JdbcTemplate jdbc;
    private final DeskService desk;
    private final DeskAccessService access;
    private final AuditTrailFacade auditTrail;
    private final DeskUsageFacade usage;
    private final PlatformTransactionManager txm;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "DESK_INVALID_INPUT"); }
    private static String clean(String s) { return s == null || s.isBlank() ? null : s.strip(); }
    private static String upOrNull(String s) { return clean(s) == null ? null : s.strip().toUpperCase(Locale.ROOT); }

    // ── Managing rules ────────────────────────────────────────────────────────

    private RuleView view(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        List<Action> actions;
        try { actions = JSON.readValue(rs.getString("actions"), ACTION_LIST); } catch (Exception e) { actions = List.of(); }
        return new RuleView(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("active"), rs.getInt("sort_order"),
                rs.getString("trigger_event"), rs.getString("cond_channel"), rs.getString("cond_type"), rs.getString("cond_priority"),
                rs.getObject("cond_category", UUID.class), rs.getString("cond_text"), rs.getString("cond_status"), actions,
                rs.getTimestamp("updated_at").toInstant());
    }

    @Transactional(readOnly = true)
    public List<RuleView> list(TenantId tenantId) {
        List<RuleView> r = jdbc.query("SELECT " + COLS + " FROM desk_automation_rules WHERE tenant_id = ? ORDER BY sort_order, created_at",
                this::view, tenantId.getValue());
        return r == null ? List.of() : r;
    }

    private RuleView load(TenantId tenantId, UUID id) {
        List<RuleView> r = jdbc.query("SELECT " + COLS + " FROM desk_automation_rules WHERE id = ? AND tenant_id = ?", this::view, id, tenantId.getValue());
        if (r == null || r.isEmpty()) throw new HandyFlowException("Rule not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return r.get(0);
    }

    private boolean exists(String sql, TenantId tenantId, UUID id) {
        Integer n = jdbc.queryForObject(sql, Integer.class, id, tenantId.getValue());
        return n != null && n > 0;
    }

    /** Everything a rule points at must belong to this company. */
    private void requireReferences(TenantId tenantId, Conditions c, List<Action> actions) {
        if (c.categoryId() != null && !exists("SELECT COUNT(*) FROM desk_categories WHERE id = ? AND tenant_id = ?", tenantId, c.categoryId())) {
            throw bad("The category in the conditions does not exist.");
        }
        for (Action a : actions) {
            switch (a.type().strip().toUpperCase(Locale.ROOT)) {
                case DeskAutomationRules.ASSIGN_USER -> {
                    if (!exists("SELECT COUNT(*) FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", tenantId, a.userId())) throw bad("That person is not an active member of this company.");
                }
                case DeskAutomationRules.ASSIGN_TEAM -> {
                    if (!exists("SELECT COUNT(*) FROM desk_teams WHERE id = ? AND tenant_id = ? AND active = TRUE", tenantId, a.teamId())) throw bad("That team does not exist or is switched off.");
                }
                case DeskAutomationRules.SET_CATEGORY -> {
                    if (!exists("SELECT COUNT(*) FROM desk_categories WHERE id = ? AND tenant_id = ? AND active = TRUE", tenantId, a.categoryId())) throw bad("That category does not exist or is switched off.");
                }
                default -> { }
            }
        }
    }

    private static List<Action> normalised(List<Action> in) {
        List<Action> out = new ArrayList<>();
        for (Action a : in) {
            out.add(new Action(a.type().strip().toUpperCase(Locale.ROOT), a.userId(), a.teamId(), a.categoryId(),
                    upOrNull(a.priority()), clean(a.text())));
        }
        return out;
    }

    private Conditions conditionsOf(RuleRequest r) {
        return new Conditions(upOrNull(r.channel()), upOrNull(r.ticketType()), upOrNull(r.priority()), r.categoryId(), clean(r.textContains()), upOrNull(r.newStatus()));
    }

    @Transactional
    public RuleView create(TenantId tenantId, UUID userId, RuleRequest req) {
        if (req == null) throw bad("Nothing to save.");
        Conditions c = conditionsOf(req);
        String problem = DeskAutomationRules.ruleProblem(req.name(), req.trigger(), c, req.actions());
        if (problem != null) throw bad(problem);
        usage.requireFeature(tenantId, DeskUsageFacade.FEATURE_ADVANCED_AUTOMATION);
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_automation_rules WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        if (n != null && n >= DeskAutomationRules.MAX_RULES) throw bad("A company can have at most " + DeskAutomationRules.MAX_RULES + " rules.");
        List<Action> actions = normalised(req.actions());
        requireReferences(tenantId, c, actions);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO desk_automation_rules (id, tenant_id, name, active, sort_order, trigger_event, cond_channel, cond_type, cond_priority, "
                        + "cond_category, cond_text, cond_status, actions, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), req.name().strip(), req.active() == null || req.active(), req.sortOrder() == null ? 0 : req.sortOrder(),
                req.trigger().strip().toUpperCase(Locale.ROOT), c.channel(), c.ticketType(), c.priority(), c.categoryId(), c.textContains(), c.newStatus(),
                toJson(actions), userId);
        auditTrail.record(tenantId, "DESK_AUTOMATION_RULE_CREATED", "DESK_AUTOMATION_RULE", id, null, Map.of("name", req.name().strip()));
        return load(tenantId, id);
    }

    @Transactional
    public RuleView update(TenantId tenantId, UUID id, RuleRequest req) {
        RuleView before = load(tenantId, id);
        if (req == null) throw bad("Nothing to save.");
        Conditions c = conditionsOf(req);
        String problem = DeskAutomationRules.ruleProblem(req.name(), req.trigger(), c, req.actions());
        if (problem != null) throw bad(problem);
        boolean active = req.active() == null ? before.active() : req.active();
        if (active) usage.requireFeature(tenantId, DeskUsageFacade.FEATURE_ADVANCED_AUTOMATION);
        List<Action> actions = normalised(req.actions());
        requireReferences(tenantId, c, actions);
        jdbc.update("UPDATE desk_automation_rules SET name = ?, active = ?, sort_order = ?, trigger_event = ?, cond_channel = ?, cond_type = ?, "
                        + "cond_priority = ?, cond_category = ?, cond_text = ?, cond_status = ?, actions = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ?",
                req.name().strip(), active, req.sortOrder() == null ? before.sortOrder() : req.sortOrder(), req.trigger().strip().toUpperCase(Locale.ROOT),
                c.channel(), c.ticketType(), c.priority(), c.categoryId(), c.textContains(), c.newStatus(), toJson(actions), id, tenantId.getValue());
        auditTrail.record(tenantId, "DESK_AUTOMATION_RULE_UPDATED", "DESK_AUTOMATION_RULE", id, Map.of("active", before.active()), Map.of("active", active));
        return load(tenantId, id);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        load(tenantId, id);
        jdbc.update("DELETE FROM desk_automation_rules WHERE id = ? AND tenant_id = ?", id, tenantId.getValue());
        auditTrail.record(tenantId, "DESK_AUTOMATION_RULE_DELETED", "DESK_AUTOMATION_RULE", id, null, Map.of("deleted", true));
    }

    @Transactional(readOnly = true)
    public List<RunView> runs(TenantId tenantId, int limit) {
        int n = Math.max(1, Math.min(limit, 200));
        List<RunView> r = jdbc.query("SELECT r.id, r.rule_name, r.ticket_id, t.ticket_number, r.trigger_event, r.outcome, r.detail, r.created_at "
                        + "FROM desk_automation_runs r LEFT JOIN desk_tickets t ON t.id = r.ticket_id WHERE r.tenant_id = ? "
                        + "AND (t.id IS NULL OR " + za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql.PREDICATE + ") "
                        + "ORDER BY r.created_at DESC LIMIT " + n,
                (rs, i) -> new RunView(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant()), runArgs(tenantId));
        return r == null ? List.of() : r;
    }

    private Object[] runArgs(TenantId tenantId) {
        var v = DeskAccess.viewerOrSystem();
        Object[] a = new Object[1 + za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql.PLACEHOLDERS];
        a[0] = tenantId.getValue();
        System.arraycopy(za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql.args(v.viewAll(), v.confidential(), v.userId()), 0, a, 1,
                za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql.PLACEHOLDERS);
        return a;
    }

    private static String toJson(List<Action> actions) {
        try { return JSON.writeValueAsString(actions); } catch (Exception e) { throw bad("Could not save the actions."); }
    }

    // ── Running rules ─────────────────────────────────────────────────────────

    private record Facts(TicketFacts facts, String number) {}

    private Facts factsOf(TenantId tenantId, UUID ticketId) {
        List<Facts> r = jdbc.query("SELECT channel, ticket_type, priority, category_id, subject, description, status, restricted, ticket_number "
                        + "FROM desk_tickets WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL",
                (rs, i) -> new Facts(new TicketFacts(rs.getString(1), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getBoolean(8)), rs.getString(9)), ticketId, tenantId.getValue());
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    private boolean featureOn(TenantId tenantId) {
        return usage.snapshot(tenantId).features().stream()
                .anyMatch(f -> DeskUsageFacade.FEATURE_ADVANCED_AUTOMATION.equals(f.key()) && f.enabled());
    }

    /** Runs every active rule for this event that matches the ticket. Never throws for a rule's own failure. */
    public void run(TenantId tenantId, UUID ticketId, String trigger, String newStatus) {
        Facts f = factsOf(tenantId, ticketId);
        if (f == null || !DeskAutomationRules.mayRunOn(f.facts())) return;
        List<RuleView> rules = jdbc.query("SELECT " + COLS + " FROM desk_automation_rules WHERE tenant_id = ? AND active = TRUE AND trigger_event = ? "
                + "ORDER BY sort_order, created_at", this::view, tenantId.getValue(), trigger);
        if (rules == null || rules.isEmpty()) return;
        if (!featureOn(tenantId)) { log.info("Automation skipped for tenant={}: plan does not include it", tenantId.getValue()); return; }
        TransactionTemplate tx = new TransactionTemplate(txm);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        for (RuleView rule : rules) {
            Conditions c = new Conditions(rule.channel(), rule.ticketType(), rule.priority(), rule.categoryId(), rule.textContains(), rule.newStatus());
            if (!DeskAutomationRules.matches(trigger, c, f.facts(), newStatus)) continue;
            int done = 0;
            String failure = null;
            for (Action a : rule.actions()) {
                try {
                    tx.executeWithoutResult(s -> apply(tenantId, ticketId, a, rule.name()));
                    done++;
                } catch (RuntimeException ex) {
                    failure = a.type() + ": " + (ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
                    break;
                }
            }
            String outcome = failure == null ? "OK" : done == 0 ? "FAILED" : "PARTIAL";
            String detail = failure == null ? done + " action(s) done" : done + " done, then failed - " + failure;
            try {
                tx.executeWithoutResult(s -> jdbc.update("INSERT INTO desk_automation_runs (id, tenant_id, rule_id, rule_name, ticket_id, trigger_event, outcome, detail, created_at) "
                        + "VALUES (?,?,?,?,?,?,?,?,?)", UUID.randomUUID(), tenantId.getValue(), rule.id(), rule.name(), ticketId, trigger, outcome,
                        detail.length() > 1000 ? detail.substring(0, 1000) : detail, Timestamp.from(Instant.now())));
            } catch (RuntimeException ex) {
                log.warn("Could not log automation run for rule={}: {}", rule.id(), ex.toString());
            }
        }
    }

    private void apply(TenantId tenantId, UUID ticketId, Action a, String ruleName) {
        switch (a.type()) {
            case DeskAutomationRules.ASSIGN_USER -> desk.assignTicket(tenantId, ticketId, a.userId());
            case DeskAutomationRules.ASSIGN_TEAM -> access.setTicketTeam(tenantId, ticketId, a.teamId());
            case DeskAutomationRules.SET_CATEGORY -> desk.updateTicket(tenantId, ticketId, new UpdateTicketRequest(null, null, a.categoryId(), null, null));
            case DeskAutomationRules.SET_PRIORITY -> desk.updateTicket(tenantId, ticketId, new UpdateTicketRequest(null, null, null, a.priority(), null));
            case DeskAutomationRules.ADD_NOTE -> desk.addComment(tenantId, ticketId, new DeskAddCommentRequest(a.text(), true, null), "Automation: " + ruleName);
            default -> throw new IllegalStateException("Unknown action " + a.type());
        }
    }
}
