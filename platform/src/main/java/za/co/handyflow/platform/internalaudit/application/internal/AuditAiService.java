package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiRules.Check;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiRules.Facts;
import za.co.handyflow.platform.internalaudit.application.internal.AuditAiRules.Outcome;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Guardrails for AI assistance (G20, first part). No model is called and no provider is chosen. This holds the per-business switch (off by default, and it can only
 * be switched on while the readiness checks are all met), the readiness view, and the single gate every future AI request must pass: the feature is on, an
 * engagement is named, and the person asking can open it through the usual engagement checks. Every request, allowed or refused, is logged.
 */
@Service
@RequiredArgsConstructor
public class AuditAiService {
    public record Settings(boolean enabled, boolean ready, List<Check> checks, List<String> features, boolean readOnly, String note) {}
    public record Decision(boolean allowed, String outcome, String message) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final EngagementAccess access;

    public Settings settings(TenantId tenant) {
        List<Check> checks = AuditAiRules.readiness(facts(tenant.getValue()));
        return new Settings(enabled(tenant.getValue()), AuditAiRules.ready(checks), checks, AuditAiRules.FEATURES, AuditAiRules.READ_ONLY,
                "AI assistance is read-only, off by default and sees only what the person asking can already open. No AI feature exists yet and no model provider is connected; this only prepares the ground.");
    }

    public Settings setEnabled(TenantId tenant, boolean on, UUID by) {
        UUID t = tenant.getValue();
        if (on) {
            List<Check> unmet = AuditAiRules.readiness(facts(t)).stream().filter(c -> c.status() != AuditAiRules.Status.MET).toList();
            if (!unmet.isEmpty()) throw new HandyFlowException("AI assistance cannot be switched on yet: " + String.join(" ", unmet.stream().map(c -> c.title() + ": " + c.reason()).toList()), HttpStatus.CONFLICT, "AUDIT_AI_NOT_READY");
        }
        boolean was = enabled(t);
        jdbc.update("INSERT INTO audit_ai_settings (tenant_id, enabled, updated_by, updated_at) VALUES (?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, updated_by = EXCLUDED.updated_by, updated_at = now()", t, on, by);
        trail.record(tenant, "AUDIT_AI_SWITCH_CHANGED", "AUDIT_AI", t, Map.of("enabled", was), Map.of("enabled", on));
        return settings(tenant);
    }

    /** The gate. Uses the usual engagement access check as the person asking; AI has no access of its own. Always logs. */
    public Decision check(TenantId tenant, UUID userId, UUID engagementId, String feature) {
        UUID t = tenant.getValue();
        boolean may = false;
        if (engagementId != null) {
            try { access.require(engagementId); may = true; } catch (RuntimeException e) { may = false; }
        }
        Outcome o = AuditAiRules.decide(enabled(t), engagementId != null, may);
        jdbc.update("INSERT INTO audit_ai_requests (tenant_id, user_id, engagement_id, feature, outcome) VALUES (?, ?, ?, ?, ?)", t, userId, engagementId, feature == null || feature.isBlank() ? AuditAiRules.CHECK : feature, o.name());
        return new Decision(o == Outcome.ALLOWED, o.name(), AuditAiRules.message(o));
    }

    public List<Map<String, Object>> recentRequests(TenantId tenant, int limit) {
        return jdbc.queryForList("SELECT id, user_id, engagement_id, feature, outcome, created_at FROM audit_ai_requests WHERE tenant_id = ? ORDER BY id DESC LIMIT ?", tenant.getValue(), Math.max(1, Math.min(limit, 200)));
    }

    private boolean enabled(UUID t) {
        List<Boolean> r = jdbc.queryForList("SELECT enabled FROM audit_ai_settings WHERE tenant_id = ?", Boolean.class, t);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    private Facts facts(UUID t) {
        boolean ai = count("SELECT count(*) FROM permissions WHERE name IN ('AUDIT_AI_USE', 'AUDIT_AI_MANAGE')", null) == 2;
        int audit = (int) count("SELECT count(*) FROM permissions WHERE name LIKE 'AUDIT\\_%'", null);
        List<Map<String, Object>> s = jdbc.queryForList("SELECT engagement_scoping, entity_scoping FROM audit_access_settings WHERE tenant_id = ?", t);
        boolean eng = !s.isEmpty() && Boolean.TRUE.equals(s.get(0).get("engagement_scoping"));
        boolean ent = !s.isEmpty() && Boolean.TRUE.equals(s.get(0).get("entity_scoping"));
        int files = (int) count("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ?", t);
        int served = (int) count("SELECT count(*) FROM audit_document_migration_items WHERE tenant_id = ? AND status = 'CUTOVER'", t);
        int fallbacks = (int) count("SELECT count(*) FROM audit_workpaper_access_log WHERE tenant_id = ? AND action IN ('FALLBACK_TO_DATABASE', 'DOCUMENT_UNAVAILABLE') AND at > now() - interval '7 days'", t);
        long log = count("SELECT count(*) FROM audit_workpaper_access_log WHERE tenant_id = ? AND at > now() - interval '7 days'", t);
        long tr = count("SELECT count(*) FROM audit_events WHERE tenant_id = ? AND action LIKE 'AUDIT\\_%' AND occurred_at > now() - interval '7 days'", t);
        return new Facts(ai, audit, eng, ent, files, served, fallbacks, log, tr);
    }

    private long count(String sql, UUID t) {
        Long n = t == null ? jdbc.queryForObject(sql, Long.class) : jdbc.queryForObject(sql, Long.class, t);
        return n == null ? 0 : n;
    }
}
