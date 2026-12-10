package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditpractice.application.internal.MisstatementRules.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The register of misstatements of an engagement, management's response to each, and a summary beside the approved materiality. Every query is limited to the firm. */
@Service
@RequiredArgsConstructor
public class MisstatementService {

    public record Row(UUID id, String ref, String description, String kind, String caption, String accountCode, BigDecimal profitEffect, BigDecimal netAssetsEffect,
                      UUID sampleId, String sampleRef, String status, String response, boolean belowTrivial) {}
    public record Overview(List<Row> items, Summary summary, Mat materiality) {}
    public record Body(String description, String kind, String caption, String accountCode, BigDecimal profitEffect, BigDecimal netAssetsEffect, UUID sampleId) {}
    public record ResolveBody(String status, String response) {}
    public record Event(String action, String note, BigDecimal profitEffect, BigDecimal netAssetsEffect, UUID byUser, OffsetDateTime at, String byName) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId t, UUID engagementId) {
        status(t, engagementId);
        List<Mat> mats = jdbc.query("SELECT overall, performance, trivial FROM ap_materiality WHERE tenant_id = ? AND engagement_id = ? AND approved_by IS NOT NULL ORDER BY version DESC LIMIT 1",
                (rs, i) -> new Mat(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), t.getValue(), engagementId);
        Mat m = mats.isEmpty() ? null : mats.get(0);
        List<Row> rows = jdbc.query("SELECT x.id, x.seq, x.description, x.kind, x.caption, x.account_code, x.profit_effect, x.net_assets_effect, x.sample_id, s.seq, x.status, x.response "
                        + "FROM ap_misstatements x LEFT JOIN ap_samples s ON s.id = x.sample_id AND s.tenant_id = x.tenant_id "
                        + "WHERE x.tenant_id = ? AND x.engagement_id = ? ORDER BY x.seq",
                (rs, i) -> {
                    BigDecimal p = rs.getBigDecimal(7), n = rs.getBigDecimal(8);
                    Integer sq = (Integer) rs.getObject(10);
                    boolean below = m != null && MisstatementRules.magnitude(new Item(rs.getString(11), p, n)).compareTo(m.trivial()) < 0;
                    return new Row(rs.getObject(1, UUID.class), String.format("MIS-%03d", rs.getInt(2)), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), p, n,
                            rs.getObject(9, UUID.class), sq == null ? null : String.format("SAMP-%03d", sq), rs.getString(11), rs.getString(12), below);
                }, t.getValue(), engagementId);
        List<Item> items = new ArrayList<>();
        for (Row r : rows) items.add(new Item(r.status(), r.profitEffect(), r.netAssetsEffect()));
        return new Overview(rows, MisstatementRules.summarise(items, m), m);
    }

    @Transactional(readOnly = true)
    public List<Event> history(TenantId t, UUID engagementId, UUID id) {
        status(t, engagementId);
        current(t, engagementId, id);
        return jdbc.query("SELECT action, note, profit_effect, net_assets_effect, by_user, at, (SELECT trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')) FROM users u WHERE u.id = by_user) FROM ap_misstatement_history WHERE tenant_id = ? AND misstatement_id = ? ORDER BY at, id",
                (rs, i) -> new Event(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getObject(5, UUID.class), rs.getObject(6, OffsetDateTime.class), rs.getString(7)), t.getValue(), id);
    }

    @Transactional
    public Overview create(TenantId t, UUID engagementId, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(MisstatementRules.bodyProblem(b.description(), b.kind(), b.profitEffect(), b.netAssetsEffect()));
        sample(t, engagementId, b.sampleId());
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { }, t.getValue() + ":ap-misstatement:" + engagementId);
        Integer next = jdbc.queryForObject("SELECT COALESCE(MAX(seq), 0) + 1 FROM ap_misstatements WHERE tenant_id = ? AND engagement_id = ?", Integer.class, t.getValue(), engagementId);
        UUID id = UUID.randomUUID();
        BigDecimal p = nz(b.profitEffect()), n = nz(b.netAssetsEffect());
        jdbc.update("INSERT INTO ap_misstatements (id, tenant_id, engagement_id, seq, description, kind, caption, account_code, profit_effect, net_assets_effect, sample_id, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                id, t.getValue(), engagementId, next, b.description().trim(), b.kind(), blank(b.caption()), blank(b.accountCode()), p, n, b.sampleId(), by);
        log(t, id, "RAISED", null, p, n, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview edit(TenantId t, UUID engagementId, UUID id, Body b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(MisstatementRules.editProblem(current(t, engagementId, id)));
        bad(MisstatementRules.bodyProblem(b.description(), b.kind(), b.profitEffect(), b.netAssetsEffect()));
        sample(t, engagementId, b.sampleId());
        BigDecimal p = nz(b.profitEffect()), n = nz(b.netAssetsEffect());
        jdbc.update("UPDATE ap_misstatements SET description = ?, kind = ?, caption = ?, account_code = ?, profit_effect = ?, net_assets_effect = ?, sample_id = ? WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.description().trim(), b.kind(), blank(b.caption()), blank(b.accountCode()), p, n, b.sampleId(), t.getValue(), engagementId, id);
        log(t, id, "EDITED", null, p, n, by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview resolve(TenantId t, UUID engagementId, UUID id, ResolveBody b, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(MisstatementRules.resolveProblem(current(t, engagementId, id), b.status(), b.response()));
        jdbc.update("UPDATE ap_misstatements SET status = ?, response = ?, resolved_by = ?, resolved_at = now() WHERE tenant_id = ? AND engagement_id = ? AND id = ?",
                b.status(), b.response().trim(), by, t.getValue(), engagementId, id);
        BigDecimal[] e = effects(t, id);
        log(t, id, b.status(), b.response().trim(), e[0], e[1], by);
        return overview(t, engagementId);
    }

    @Transactional
    public Overview reopen(TenantId t, UUID engagementId, UUID id, String reason, UUID by) {
        bad(WorkpaperRules.openProblem(status(t, engagementId)));
        bad(MisstatementRules.reopenProblem(current(t, engagementId, id), reason));
        jdbc.update("UPDATE ap_misstatements SET status = 'IDENTIFIED', response = NULL, resolved_by = NULL, resolved_at = NULL WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t.getValue(), engagementId, id);
        BigDecimal[] e = effects(t, id);
        log(t, id, "REOPENED", reason.trim(), e[0], e[1], by);
        return overview(t, engagementId);
    }

    // ---- helpers ----

    private void log(TenantId t, UUID id, String action, String note, BigDecimal p, BigDecimal n, UUID by) {
        jdbc.update("INSERT INTO ap_misstatement_history (tenant_id, misstatement_id, action, note, profit_effect, net_assets_effect, by_user) VALUES (?,?,?,?,?,?,?)", t.getValue(), id, action, note, p, n, by);
    }

    private BigDecimal[] effects(TenantId t, UUID id) {
        return jdbc.query("SELECT profit_effect, net_assets_effect FROM ap_misstatements WHERE tenant_id = ? AND id = ?", (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2)}, t.getValue(), id).get(0);
    }

    private String current(TenantId t, UUID engagementId, UUID id) {
        List<String> s = jdbc.query("SELECT status FROM ap_misstatements WHERE tenant_id = ? AND engagement_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId, id);
        if (s.isEmpty()) throw new ResourceNotFoundException("Misstatement", id.toString());
        return s.get(0);
    }

    private void sample(TenantId t, UUID engagementId, UUID sampleId) {
        if (sampleId == null) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM ap_samples WHERE tenant_id = ? AND engagement_id = ? AND id = ?", Integer.class, t.getValue(), engagementId, sampleId);
        if (n == null || n == 0) throw new HandyFlowException("That sample is not on this engagement", HttpStatus.BAD_REQUEST, "INVALID");
    }

    private String status(TenantId t, UUID engagementId) {
        List<String> s = jdbc.query("SELECT status FROM ap_engagements WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t.getValue(), engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("Engagement", engagementId.toString());
        return s.get(0);
    }

    private static BigDecimal nz(BigDecimal b) { return b == null ? BigDecimal.ZERO : b; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void bad(String problem) {
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
    }
}
