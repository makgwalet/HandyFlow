package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceRules.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Trial balance snapshots of an engagement and the lead schedule built from them. Snapshots are never edited. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class TrialBalanceService {

    public record Row(UUID id, String ref, String label, String kind, LocalDate periodEnd, int lines, BigDecimal totalDebit, BigDecimal totalCredit, BigDecimal difference) {}
    public record LineRow(String accountCode, String accountName, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}
    public record Detail(Row snapshot, String sourceNote, List<LineRow> lines) {}
    public record ImportBody(String label, String kind, LocalDate periodEnd, String sourceNote, String text) {}
    public record LeadSchedule(Row current, Row prior, List<LeadRow> rows, List<Unmapped> unmapped) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Row> list(TenantId t, UUID engagementId) {
        status(t, engagementId);
        return jdbc.query(ROW_SQL + "WHERE s.tenant_id = ? AND s.engagement_id = ? ORDER BY s.seq DESC", (rs, i) -> row(rs), t.getValue(), engagementId);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        List<Row> r = jdbc.query(ROW_SQL + "WHERE s.tenant_id = ? AND s.engagement_id = ? AND s.id = ?", (rs, i) -> row(rs), t.getValue(), engagementId, id);
        if (r.isEmpty()) throw new ResourceNotFoundException("Trial balance", id.toString());
        List<String> note = jdbc.query("SELECT source_note FROM ap_tb_snapshots WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), id);
        List<LineRow> lines = jdbc.query("SELECT account_code, account_name, debit, credit FROM ap_tb_lines WHERE tenant_id = ? AND snapshot_id = ? ORDER BY seq",
                (rs, i) -> new LineRow(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(3).subtract(rs.getBigDecimal(4))), t.getValue(), id);
        return new Detail(r.get(0), note.isEmpty() ? null : note.get(0), lines);
    }

    @Transactional
    public Detail importTb(TenantId t, UUID engagementId, ImportBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(TrialBalanceRules.snapshotProblem(b.label(), b.kind(), b.periodEnd()));
        Parsed p = TrialBalanceRules.parse(b.text());
        if (!p.problems().isEmpty()) bad("The trial balance could not be read: " + String.join(" ", p.problems()));
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-tb:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_tb_snapshots WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO ap_tb_snapshots (id, tenant_id, engagement_id, seq, label, kind, period_end, source_note, total_debit, total_credit, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.label().trim(), b.kind(), b.periodEnd(), b.sourceNote() == null || b.sourceNote().isBlank() ? null : b.sourceNote().trim(),
                TrialBalanceRules.totalDebit(p.lines()), TrialBalanceRules.totalCredit(p.lines()), by);
        int seq = 0;
        for (Line l : p.lines())
            jdbc.update("INSERT INTO ap_tb_lines (tenant_id, snapshot_id, seq, account_code, account_name, debit, credit) VALUES (?,?,?,?,?,?,?)", t.getValue(), id, ++seq, l.code(), l.name(), l.debit(), l.credit());
        return detail(t, engagementId, id);
    }

    /** The lead schedule uses the latest current and the latest prior snapshot. */
    @Transactional(readOnly = true)
    public LeadSchedule lead(TenantId t, UUID engagementId) {
        status(t, engagementId);
        Row cur = latest(t, engagementId, "CURRENT"), pri = latest(t, engagementId, "PRIOR");
        List<Mapped> map = jdbc.query("SELECT account_code, account_name, fs_caption, in_scope FROM ap_account_map WHERE tenant_id = ? AND engagement_id = ?",
                (rs, i) -> new Mapped(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBoolean(4)), t.getValue(), engagementId);
        Lead l = TrialBalanceRules.lead(map, cur == null ? null : balances(t, cur.id()), pri == null ? null : balances(t, pri.id()));
        return new LeadSchedule(cur, pri, l.rows(), l.unmapped());
    }

    // ---- helpers ----

    private static final String ROW_SQL = "SELECT s.id, s.seq, s.label, s.kind, s.period_end, (SELECT count(*) FROM ap_tb_lines l WHERE l.tenant_id = s.tenant_id AND l.snapshot_id = s.id), s.total_debit, s.total_credit "
            + "FROM ap_tb_snapshots s ";

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        BigDecimal d = rs.getBigDecimal(7), c = rs.getBigDecimal(8);
        return new Row(rs.getObject(1, UUID.class), String.format("TB-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getInt(6), d, c, TrialBalanceRules.difference(d, c));
    }

    private Row latest(TenantId t, UUID engagementId, String kind) {
        List<Row> r = jdbc.query(ROW_SQL + "WHERE s.tenant_id = ? AND s.engagement_id = ? AND s.kind = ? ORDER BY s.seq DESC LIMIT 1", (rs, i) -> row(rs), t.getValue(), engagementId, kind);
        return r.isEmpty() ? null : r.get(0);
    }

    private List<Bal> balances(TenantId t, UUID snapshotId) {
        return jdbc.query("SELECT account_code, account_name, debit - credit FROM ap_tb_lines WHERE tenant_id = ? AND snapshot_id = ?",
                (rs, i) -> new Bal(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)), t.getValue(), snapshotId);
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
