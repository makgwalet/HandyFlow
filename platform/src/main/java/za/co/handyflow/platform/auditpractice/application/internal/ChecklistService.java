package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Firm-written going-concern and subsequent-events checklists of an engagement. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class ChecklistService {

    public record Item(UUID id, String ref, String listKind, String text, LocalDate itemDate, String status, String note) {}
    public record Body(String listKind, String text, LocalDate itemDate) {}
    public record ResolveBody(String status, String note) {}
    public record Event(String action, String note, OffsetDateTime at) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Item> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query("SELECT id, list_kind, seq, text, item_date, status, note FROM ap_check_items WHERE tenant_id = ? AND engagement_id = ? ORDER BY list_kind, seq",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), ("GOING_CONCERN".equals(rs.getString(2)) ? "GC-" : "SE-") + String.format("%02d", rs.getInt(3)), rs.getString(2), rs.getString(4),
                        rs.getObject(5, LocalDate.class), rs.getString(6), rs.getString(7)), t.getValue(), engagementId);
    }

    @Transactional(readOnly = true)
    public List<Event> history(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        current(t, engagementId, id);
        return jdbc.query("SELECT action, note, at FROM ap_check_history WHERE tenant_id = ? AND item_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getObject(3, OffsetDateTime.class)), t.getValue(), id);
    }

    @Transactional
    public List<Item> add(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(ChecklistRules.kindProblem(b.listKind()));
        bad(ChecklistRules.textProblem(b.text()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-check:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_check_items WHERE tenant_id = ? AND engagement_id = ? AND list_kind = ?", Integer.class, t.getValue(), engagementId, b.listKind());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_check_items (id, tenant_id, engagement_id, list_kind, seq, text, item_date, created_by) VALUES (?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, b.listKind(), next, b.text().trim(), b.itemDate(), by);
        log(t, id, "ADDED", null, by);
        return list(t, engagementId);
    }

    @Transactional
    public List<Item> edit(TenantId t, UUID engagementId, UUID id, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Item c = current(t, engagementId, id);
        bad(ChecklistRules.editProblem(c.status()));
        bad(ChecklistRules.textProblem(b.text()));
        jdbc.update("UPDATE ap_check_items SET text = ?, item_date = ? WHERE tenant_id = ? AND id = ?", b.text().trim(), b.itemDate(), t.getValue(), id);
        log(t, id, "EDITED", null, by);
        return list(t, engagementId);
    }

    @Transactional
    public List<Item> resolve(TenantId t, UUID engagementId, UUID id, ResolveBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Item c = current(t, engagementId, id);
        bad(ChecklistRules.resolveProblem(c.status(), b.status(), b.note()));
        jdbc.update("UPDATE ap_check_items SET status = ?, note = ?, resolved_by = ?, resolved_at = now() WHERE tenant_id = ? AND id = ?", b.status(), b.note().trim(), by, t.getValue(), id);
        log(t, id, b.status(), b.note().trim(), by);
        return list(t, engagementId);
    }

    @Transactional
    public List<Item> reopen(TenantId t, UUID engagementId, UUID id, String reason, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        Item c = current(t, engagementId, id);
        bad(ChecklistRules.reopenProblem(c.status(), reason));
        jdbc.update("UPDATE ap_check_items SET status = 'OPEN', note = NULL, resolved_by = NULL, resolved_at = NULL WHERE tenant_id = ? AND id = ?", t.getValue(), id);
        log(t, id, "REOPENED", reason.trim(), by);
        return list(t, engagementId);
    }

    private void log(TenantId t, UUID itemId, String action, String note, UUID by) {
        jdbc.update("INSERT INTO ap_check_history (tenant_id, item_id, action, note, by_user) VALUES (?,?,?,?,?)", t.getValue(), itemId, action, note, by);
    }

    private Item current(TenantId t, UUID engagementId, UUID id) {
        return list(t, engagementId).stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Checklist item", id.toString()));
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
