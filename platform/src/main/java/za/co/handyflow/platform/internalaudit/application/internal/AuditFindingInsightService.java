package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.FindingInsightRules.Candidate;
import za.co.handyflow.platform.internalaudit.application.internal.FindingInsightRules.Suggestion;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Root-cause category, the confirmed repeat link and suggestions for findings (V1137). */
@Service
@RequiredArgsConstructor
public class AuditFindingInsightService {

    public record RepeatOf(UUID id, String title, String engagementName, String status) {}
    public record Insight(UUID findingId, String rootCauseCategory, RepeatOf repeatOf, int timesRepeated) {}
    public record Guide(Map<String, String> categories, Map<String, String> severity) {}
    public record Count(String category, long findings) {}
    public record Summary(List<Count> rootCauses, long uncategorised, long repeatFindings, long repeatChains) {}

    private static final int LOOKBACK = 300;

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public Guide guide() { return new Guide(FindingInsightRules.CATEGORIES, FindingInsightRules.SEVERITY_GUIDE); }

    /** Earlier findings that may be the same problem, best first. The auditor decides; nothing is linked here. */
    @Transactional(readOnly = true)
    public List<Suggestion> similar(TenantId tenant, UUID engagementId, String title) {
        UUID t = tenant.getValue();
        UUID area = jdbc.queryForList("SELECT universe_entry_id FROM audit_engagements WHERE tenant_id = ? AND id = ?", UUID.class, t, engagementId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditEngagement", engagementId.toString()));
        List<Candidate> earlier = jdbc.query("""
                SELECT f.id, f.title, e.name, f.status, (e.universe_entry_id = ?) FROM audit_findings f JOIN audit_engagements e ON e.id = f.engagement_id
                 WHERE f.tenant_id = ? ORDER BY f.created_at DESC LIMIT ?""",
                (rs, i) -> new Candidate((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), area, t, LOOKBACK);
        return FindingInsightRules.suggest(title, earlier);
    }

    @Transactional(readOnly = true)
    public Insight insight(TenantId tenant, UUID findingId) {
        return jdbc.query(SELECT + " WHERE f.tenant_id = ? AND f.id = ?", (rs, i) -> map(rs), tenant.getValue(), findingId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("AuditFinding", findingId.toString()));
    }

    @Transactional(readOnly = true)
    public Map<UUID, Insight> forEngagement(TenantId tenant, UUID engagementId) {
        Map<UUID, Insight> m = new LinkedHashMap<>();
        jdbc.query(SELECT + " WHERE f.tenant_id = ? AND f.engagement_id = ? ORDER BY f.created_at", (rs, i) -> { Insight x = map(rs); m.put(x.findingId(), x); return x; }, tenant.getValue(), engagementId);
        return m;
    }

    private static final String SELECT = """
            SELECT f.id, f.root_cause_category, r.id, r.title, re.name, r.status,
                   (WITH RECURSIVE chain(id, depth) AS (SELECT f.repeat_of_finding_id, 1 WHERE f.repeat_of_finding_id IS NOT NULL
                                                        UNION ALL SELECT x.repeat_of_finding_id, c.depth + 1 FROM audit_findings x JOIN chain c ON x.id = c.id
                                                         WHERE x.repeat_of_finding_id IS NOT NULL AND c.depth < 10)
                    SELECT count(*) FROM chain)
              FROM audit_findings f
              LEFT JOIN audit_findings r ON r.id = f.repeat_of_finding_id
              LEFT JOIN audit_engagements re ON re.id = r.engagement_id
            """;

    private static Insight map(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID repeat = (UUID) rs.getObject(3);
        return new Insight((UUID) rs.getObject(1), rs.getString(2), repeat == null ? null : new RepeatOf(repeat, rs.getString(4), rs.getString(5), rs.getString(6)), rs.getInt(7));
    }

    /** Sets the category and/or the earlier finding this repeats. Either may be cleared by sending null. */
    @Transactional
    public Insight classify(TenantId tenant, UUID findingId, String category, UUID repeatOf, UUID by) {
        UUID t = tenant.getValue();
        Insight before = insight(tenant, findingId);
        String problem = FindingInsightRules.categoryProblem(category);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, FindingInsightRules.INVALID_CODE);
        if (repeatOf != null) {
            Boolean earlier = jdbc.queryForList("SELECT (r.created_at < f.created_at) FROM audit_findings f, audit_findings r WHERE f.tenant_id = ? AND f.id = ? AND r.tenant_id = ? AND r.id = ?",
                    Boolean.class, t, findingId, t, repeatOf).stream().findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("AuditFinding", repeatOf.toString()));
            problem = FindingInsightRules.repeatProblem(findingId, repeatOf, Boolean.TRUE.equals(earlier));
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, FindingInsightRules.INVALID_CODE);
        }
        jdbc.update("UPDATE audit_findings SET root_cause_category = ?, repeat_of_finding_id = ? WHERE tenant_id = ? AND id = ?",
                category == null || category.isBlank() ? null : category, repeatOf, t, findingId);
        Map<String, Object> was = new LinkedHashMap<>(), now = new LinkedHashMap<>();
        was.put("rootCauseCategory", String.valueOf(before.rootCauseCategory())); was.put("repeatOf", before.repeatOf() == null ? "none" : before.repeatOf().id().toString());
        now.put("rootCauseCategory", String.valueOf(category)); now.put("repeatOf", repeatOf == null ? "none" : repeatOf.toString());
        trail.record(tenant, "FINDING_CLASSIFIED", "FINDING", findingId, was, now);
        return insight(tenant, findingId);
    }

    /** Company-wide: how many findings fall under each root cause, and how many repeat an earlier one. */
    @Transactional(readOnly = true)
    public Summary summary(TenantId tenant) {
        UUID t = tenant.getValue();
        List<Count> counts = jdbc.query("SELECT root_cause_category, count(*) FROM audit_findings WHERE tenant_id = ? AND root_cause_category IS NOT NULL GROUP BY 1 ORDER BY 2 DESC, 1",
                (rs, i) -> new Count(rs.getString(1), rs.getLong(2)), t);
        long none = jdbc.queryForObject("SELECT count(*) FROM audit_findings WHERE tenant_id = ? AND root_cause_category IS NULL", Long.class, t);
        long repeats = jdbc.queryForObject("SELECT count(*) FROM audit_findings WHERE tenant_id = ? AND repeat_of_finding_id IS NOT NULL", Long.class, t);
        long chains = jdbc.queryForObject("SELECT count(DISTINCT repeat_of_finding_id) FROM audit_findings WHERE tenant_id = ? AND repeat_of_finding_id IS NOT NULL", Long.class, t);
        return new Summary(counts, none, repeats, chains);
    }
}
