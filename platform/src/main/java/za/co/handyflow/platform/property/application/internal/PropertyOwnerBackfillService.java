package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.GlAuditRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Journals for owner statements that were issued or paid before posting was switched on (PR-23), and a check that every
 * issued statement has its journals.
 *
 * <p>Controls: the dry run posts nothing. A different person (or an administrator) confirms a date range after reading the list.
 * Only then can the run be executed, and only items inside the confirmed range are posted. Each post uses the same key as a live
 * post, so running twice, or posting a statement by hand first, can never make a second journal.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropertyOwnerBackfillService {

    public record Run(UUID id, String status, int items, int blocked, LocalDate earliest, LocalDate latest, LocalDate confirmedFrom, LocalDate confirmedTo,
                      String confirmNote, Integer posted, Integer failed, java.time.OffsetDateTime createdAt) {}
    public record Item(UUID statementId, String event, LocalDate journalDate, String owner, String number, BigDecimal amount, String problem, String outcome) {}
    public record Check(int issued, int paid, int issueMissing, int paidMissing, int failed, boolean enabled, List<Item> missing) {}

    private final JdbcTemplate jdbc;
    private final PropertyOwnerGlService gl;

    // ── Dry run ─────────────────────────────────────────────────────────────

    /** Lists what would be posted. Posts nothing. An earlier run that was not executed is marked superseded. */
    @Transactional
    public Run dryRun(TenantId t, UUID user) {
        var g = gl.settings(t);
        jdbc.update("UPDATE property_owner_gl_backfill_runs SET status = 'SUPERSEDED' WHERE tenant_id = ? AND status IN ('DRY_RUN','RANGE_CONFIRMED')", t.getValue());
        UUID run = UUID.randomUUID();
        jdbc.update("INSERT INTO property_owner_gl_backfill_runs (id, tenant_id, created_by) VALUES (?, ?, ?)", run, t.getValue(), user);
        List<Item> found = missing(t);
        String settingsProblem = g.enabled() ? null : "Owner statement posting is switched off";
        int blocked = 0;
        LocalDate earliest = null, latest = null;
        for (Item i : found) {
            String problem = i.problem() != null ? i.problem() : settingsProblem;
            if (problem != null) blocked++;
            earliest = earliest == null || i.journalDate().isBefore(earliest) ? i.journalDate() : earliest;
            latest = latest == null || i.journalDate().isAfter(latest) ? i.journalDate() : latest;
            jdbc.update("INSERT INTO property_owner_gl_backfill_items (id, run_id, tenant_id, statement_id, event, journal_date, owner_name, number, amount, problem) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), run, t.getValue(), i.statementId(), i.event(), Date.valueOf(i.journalDate()), i.owner(), i.number(), i.amount(), problem);
        }
        jdbc.update("UPDATE property_owner_gl_backfill_runs SET items = ?, blocked = ?, earliest = ?, latest = ? WHERE id = ?",
                found.size(), blocked, earliest == null ? null : Date.valueOf(earliest), latest == null ? null : Date.valueOf(latest), run);
        return get(t, run);
    }

    /** Statements that are issued (or paid) and have no posted journal for that event. */
    private List<Item> missing(TenantId t) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT s.id, s.number, s.status, s.issued_at, s.paid_on, s.payout, s.collected, o.name,
                       EXISTS (SELECT 1 FROM property_owner_gl_posts p WHERE p.statement_id = s.id AND p.event = 'ISSUE' AND p.status = 'POSTED') AS issue_done,
                       EXISTS (SELECT 1 FROM property_owner_gl_posts p WHERE p.statement_id = s.id AND p.event = 'PAID' AND p.status = 'POSTED') AS paid_done
                  FROM property_owner_statements s JOIN property_owners o ON o.id = s.owner_id
                 WHERE s.tenant_id = ? AND s.status IN ('ISSUED','PAID') ORDER BY s.issued_at, s.number""", t.getValue());
        List<Item> out = new java.util.ArrayList<>();
        for (Map<String, Object> r : rows) {
            UUID id = (UUID) r.get("id");
            LocalDate issued = r.get("issued_at") == null ? LocalDate.now() : ((java.sql.Timestamp) r.get("issued_at")).toLocalDateTime().toLocalDate();
            if (!(Boolean) r.get("issue_done"))
                out.add(new Item(id, "ISSUE", issued, (String) r.get("name"), (String) r.get("number"), (BigDecimal) r.get("collected"), null, null));
            if ("PAID".equals(r.get("status")) && !(Boolean) r.get("paid_done")) {
                LocalDate paid = r.get("paid_on") == null ? issued : ((Date) r.get("paid_on")).toLocalDate();
                out.add(new Item(id, "PAID", paid, (String) r.get("name"), (String) r.get("number"), (BigDecimal) r.get("payout"), null, null));
            }
        }
        return out;
    }

    // ── Confirm ─────────────────────────────────────────────────────────────

    @Transactional
    public Run confirm(TenantId t, UUID runId, LocalDate from, LocalDate to, String note, UUID user, boolean admin) {
        Run r = get(t, runId);
        if (!"DRY_RUN".equals(r.status())) throw new HandyFlowException("Only the latest dry run that has not been confirmed can be confirmed.", HttpStatus.CONFLICT, "BF_STATE");
        UUID creator = jdbc.queryForList("SELECT created_by FROM property_owner_gl_backfill_runs WHERE id = ?", UUID.class, runId).stream().findFirst().orElse(null);
        if (!admin && user != null && user.equals(creator)) throw new HandyFlowException("Someone other than the person who ran the dry run must confirm it.", HttpStatus.BAD_REQUEST, "BF_SAME_PERSON");
        String problem = GlAuditRules.rangeProblem(from, to, r.earliest(), r.latest());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BF_RANGE");
        if (note == null || note.trim().length() < 5) throw new HandyFlowException("Write a short note saying what you reviewed.", HttpStatus.BAD_REQUEST, "BF_NOTE");
        jdbc.update("UPDATE property_owner_gl_backfill_runs SET status = 'RANGE_CONFIRMED', confirmed_from = ?, confirmed_to = ?, confirmed_by = ?, confirmed_at = now(), confirm_note = ? WHERE id = ? AND tenant_id = ?",
                Date.valueOf(from), Date.valueOf(to), user, note.trim(), runId, t.getValue());
        return get(t, runId);
    }

    // ── Execute ─────────────────────────────────────────────────────────────

    /** Posts the items inside the confirmed range. Items with a problem are skipped and left for the person to fix. Not in one transaction on purpose: each post stands alone. */
    public Run execute(TenantId t, UUID runId, UUID bankAccountId, UUID user) {
        Run r = get(t, runId);
        if (!"RANGE_CONFIRMED".equals(r.status())) throw new HandyFlowException("Run the dry run and have the date range confirmed first.", HttpStatus.CONFLICT, "BF_NOT_CONFIRMED");
        if (!gl.settings(t).enabled()) throw new HandyFlowException("Turn on owner statement posting in the Property settings first.", HttpStatus.CONFLICT, "OWNER_GL_OFF");
        List<Map<String, Object>> items = jdbc.queryForList("""
                SELECT id, statement_id, event FROM property_owner_gl_backfill_items
                 WHERE run_id = ? AND tenant_id = ? AND problem IS NULL AND outcome IS NULL AND journal_date BETWEEN ? AND ? ORDER BY journal_date, event""",
                runId, t.getValue(), Date.valueOf(r.confirmedFrom()), Date.valueOf(r.confirmedTo()));
        int posted = 0, failed = 0;
        for (Map<String, Object> it : items) {
            String outcome;
            try { outcome = gl.postForBackfill(t, (UUID) it.get("statement_id"), (String) it.get("event"), bankAccountId); }
            catch (RuntimeException e) { log.error("[Property] Owner back-fill item failed: {}", e.getMessage(), e); outcome = "FAILED"; }
            if (outcome == null) outcome = "FAILED";
            if ("POSTED".equals(outcome)) posted++; else if ("FAILED".equals(outcome)) failed++;
            jdbc.update("UPDATE property_owner_gl_backfill_items SET outcome = ? WHERE id = ?", outcome, it.get("id"));
        }
        jdbc.update("UPDATE property_owner_gl_backfill_runs SET status = 'EXECUTED', posted = ?, failed = ?, executed_by = ?, executed_at = now() WHERE id = ? AND tenant_id = ?",
                posted, failed, user, runId, t.getValue());
        return get(t, runId);
    }

    // ── Reading ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Run get(TenantId t, UUID id) {
        List<Run> r = jdbc.query("""
                SELECT id, status, items, blocked, earliest, latest, confirmed_from, confirmed_to, confirm_note, posted, failed, created_at
                  FROM property_owner_gl_backfill_runs WHERE id = ? AND tenant_id = ?""", (rs, i) -> new Run(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getInt(4),
                date(rs.getDate(5)), date(rs.getDate(6)), date(rs.getDate(7)), date(rs.getDate(8)), rs.getString(9), (Integer) rs.getObject(10), (Integer) rs.getObject(11),
                rs.getObject(12, java.time.OffsetDateTime.class)), id, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Back-fill run", id.toString());
        return r.get(0);
    }

    @Transactional(readOnly = true)
    public List<Run> list(TenantId t) {
        return jdbc.queryForList("SELECT id FROM property_owner_gl_backfill_runs WHERE tenant_id = ? ORDER BY created_at DESC LIMIT 10", UUID.class, t.getValue())
                .stream().map(id -> get(t, id)).toList();
    }

    @Transactional(readOnly = true)
    public List<Item> items(TenantId t, UUID runId, int limit) {
        get(t, runId);
        return jdbc.query("SELECT statement_id, event, journal_date, owner_name, number, amount, problem, outcome FROM property_owner_gl_backfill_items WHERE run_id = ? AND tenant_id = ? ORDER BY journal_date, number LIMIT ?",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getString(7), rs.getString(8)),
                runId, t.getValue(), Math.max(1, Math.min(limit, 2000)));
    }

    /** The owner statement part of the Accounting check: read only, posts nothing. */
    @Transactional(readOnly = true)
    public Check check(TenantId t) {
        List<Item> gaps = missing(t);
        int issued = count(t, "s.status IN ('ISSUED','PAID')"), paid = count(t, "s.status = 'PAID'");
        int im = (int) gaps.stream().filter(i -> "ISSUE".equals(i.event())).count(), pm = gaps.size() - im;
        Integer failed = jdbc.queryForObject("""
                SELECT count(*) FROM property_owner_statements s WHERE s.tenant_id = ? AND s.status IN ('ISSUED','PAID') AND EXISTS (
                  SELECT 1 FROM property_owner_gl_posts p WHERE p.statement_id = s.id AND p.status = 'FAILED'
                     AND NOT EXISTS (SELECT 1 FROM property_owner_gl_posts q WHERE q.statement_id = s.id AND q.event = p.event AND q.status = 'POSTED'))""", Integer.class, t.getValue());
        return new Check(issued, paid, im, pm, failed == null ? 0 : failed, gl.settings(t).enabled(), gaps.size() > 50 ? gaps.subList(0, 50) : gaps);
    }

    private int count(TenantId t, String where) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM property_owner_statements s WHERE s.tenant_id = ? AND " + where, Integer.class, t.getValue());
        return n == null ? 0 : n;
    }

    private static LocalDate date(Date d) { return d == null ? null : d.toLocalDate(); }
}
