package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The firm's tick marks and the tie-out register of an engagement. Every query is limited to the firm. */
@Service("auditPracticeTieOutService")
@RequiredArgsConstructor
public class TieOutService {

    public record Tick(UUID id, String symbol, String meaning, boolean active) {}
    public record TickBody(String symbol, String meaning) {}
    public record Row(UUID id, String ref, String description, UUID workpaperId, String workpaperRef, String labelA, BigDecimal amountA, String labelB, BigDecimal amountB,
                      BigDecimal difference, String explanation, UUID tickId, String tickSymbol, String state) {}
    public record Overview(List<Row> items, TieOutRules.Summary summary) {}
    public record Body(String description, UUID workpaperId, String labelA, BigDecimal amountA, String labelB, BigDecimal amountB, String explanation, UUID tickId) {}

    private final JdbcTemplate jdbc;

    // ---- tick marks (firm-wide) ----

    @Transactional(readOnly = true)
    public List<Tick> ticks(TenantId t) {
        return jdbc.query("SELECT id, symbol, meaning, active FROM ap_tick_marks WHERE tenant_id = ? ORDER BY active DESC, lower(symbol)",
                (rs, i) -> new Tick(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4)), t.getValue());
    }

    @Transactional
    public List<Tick> addTick(TenantId t, TickBody b, UUID by) {
        bad(TieOutRules.tickProblem(b.symbol(), b.meaning()));
        Integer same = jdbc.queryForObject("SELECT count(*) FROM ap_tick_marks WHERE tenant_id = ? AND lower(symbol) = lower(?)", Integer.class, t.getValue(), b.symbol().trim());
        if (same != null && same > 0) bad("That symbol is already in the legend");
        jdbc.update("INSERT INTO ap_tick_marks (tenant_id, symbol, meaning, created_by) VALUES (?,?,?,?)", t.getValue(), b.symbol().trim(), b.meaning().trim(), by);
        return ticks(t);
    }

    @Transactional
    public List<Tick> setTickActive(TenantId t, UUID id, boolean active) {
        int n = jdbc.update("UPDATE ap_tick_marks SET active = ? WHERE tenant_id = ? AND id = ?", active, t.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("Tick mark", id.toString());
        return ticks(t);
    }

    // ---- tie-outs ----

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<Row> rows = jdbc.query("SELECT x.id, x.seq, x.description, x.workpaper_id, w.seq, x.label_a, x.amount_a, x.label_b, x.amount_b, x.difference, x.explanation, x.tick_id, k.symbol "
                        + "FROM ap_tieouts x LEFT JOIN ap_workpapers w ON w.id = x.workpaper_id AND w.tenant_id = x.tenant_id "
                        + "LEFT JOIN ap_tick_marks k ON k.id = x.tick_id AND k.tenant_id = x.tenant_id "
                        + "WHERE x.tenant_id = ? AND x.engagement_id = ? ORDER BY x.seq",
                (rs, i) -> {
                    Integer wq = (Integer) rs.getObject(5);
                    return new Row(rs.getObject(1, UUID.class), String.format("TIE-%03d", rs.getInt(2)), rs.getString(3), rs.getObject(4, UUID.class), wq == null ? null : String.format("WP-%03d", wq),
                            rs.getString(6), rs.getBigDecimal(7), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getString(11), rs.getObject(12, UUID.class), rs.getString(13),
                            TieOutRules.state(rs.getBigDecimal(7), rs.getBigDecimal(9), rs.getString(11)));
                }, t.getValue(), engagementId);
        List<String> states = new ArrayList<>();
        for (Row r : rows) states.add(r.state());
        return new Overview(rows, TieOutRules.summarise(states));
    }

    @Transactional
    public Overview create(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(TieOutRules.bodyProblem(b.description(), b.labelA(), b.amountA(), b.labelB(), b.amountB(), b.explanation()));
        links(t, engagementId, b);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-tieout:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_tieouts WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        jdbc.update("INSERT INTO ap_tieouts (tenant_id, engagement_id, seq, description, workpaper_id, label_a, amount_a, label_b, amount_b, explanation, tick_id, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                t.getValue(), engagementId, next, b.description().trim(), b.workpaperId(), b.labelA().trim(), b.amountA(), b.labelB().trim(), b.amountB(), blank(b.explanation()), b.tickId(), by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview edit(TenantId t, UUID engagementId, UUID id, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(TieOutRules.bodyProblem(b.description(), b.labelA(), b.amountA(), b.labelB(), b.amountB(), b.explanation()));
        links(t, engagementId, b);
        int n = jdbc.update("UPDATE ap_tieouts SET description = ?, workpaper_id = ?, label_a = ?, amount_a = ?, label_b = ?, amount_b = ?, explanation = ?, tick_id = ?, updated_by = ?, updated_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.description().trim(), b.workpaperId(), b.labelA().trim(), b.amountA(), b.labelB().trim(), b.amountB(), blank(b.explanation()), b.tickId(), by, t.getValue(), engagementId, id);
        if (n == 0) throw new ResourceNotFoundException("Tie-out", id.toString());
        return overview(t, engagementId);
    }

    @Transactional
    public Overview delete(TenantId t, UUID engagementId, UUID id) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        int n = jdbc.update("DELETE FROM ap_tieouts WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, id);
        if (n == 0) throw new ResourceNotFoundException("Tie-out", id.toString());
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private void links(TenantId t, UUID engagementId, Body b) {
        if (b.workpaperId() != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_workpapers WHERE tenant_id = ? AND engagement_id = ? AND id = ?", Integer.class, t.getValue(), engagementId, b.workpaperId());
            if (n == null || n == 0) bad("That workpaper is not on this engagement");
        }
        if (b.tickId() != null) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_tick_marks WHERE tenant_id = ? AND id = ? AND active", Integer.class, t.getValue(), b.tickId());
            if (n == null || n == 0) bad("That tick mark is not in the legend or has been switched off");
        }
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
