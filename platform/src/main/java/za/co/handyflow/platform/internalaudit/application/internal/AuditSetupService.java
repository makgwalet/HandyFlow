package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/** Guided setup checklist (worked out from what exists) and usage meters with optional soft limits (V1141). Read-only except for the limits. */
@Service
@RequiredArgsConstructor
public class AuditSetupService {
    public record SetupStep(String key, String title, String why, String section, boolean required, boolean done, String detail) {}
    public record Setup(List<SetupStep> steps, SetupUsageRules.Progress progress) {}
    public record Meter(String key, String label, long used, Integer softLimit, String status) {}
    public record Usage(List<Meter> meters, String note) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private long count(String sql, UUID t) { Long n = jdbc.queryForObject(sql, Long.class, t); return n == null ? 0 : n; }

    @Transactional(readOnly = true)
    public Setup setup(TenantId tenant) {
        UUID t = tenant.getValue();
        long universe = count("SELECT count(*) FROM audit_universe_entries WHERE tenant_id = ? AND active", t);
        long risks = count("SELECT count(*) FROM audit_risks WHERE tenant_id = ?", t);
        boolean settings = count("SELECT count(*) FROM audit_settings WHERE tenant_id = ?", t) > 0;
        boolean retention = count("SELECT count(*) FROM audit_retention_settings WHERE tenant_id = ?", t) > 0;
        long methodology = count("SELECT count(*) FROM audit_methodology_versions WHERE tenant_id = ? AND status = 'PUBLISHED'", t);
        long plans = count("SELECT count(DISTINCT plan_id) FROM audit_plan_entries WHERE tenant_id = ?", t);
        long capacity = count("SELECT count(*) FROM audit_auditor_capacity WHERE tenant_id = ?", t);
        long engagements = count("SELECT count(*) FROM audit_engagements WHERE tenant_id = ?", t);
        List<SetupStep> steps = List.of(
                new SetupStep("UNIVERSE", "Build the audit universe", "The areas that can be audited. Everything else hangs off them.", "universe", true, universe > 0, universe + " active area" + (universe == 1 ? "" : "s")),
                new SetupStep("RISKS", "Record the main risks", "Risks and controls tell you which areas to audit first.", "risks", true, risks > 0, risks + " risk" + (risks == 1 ? "" : "s")),
                new SetupStep("SETTINGS", "Review the audit settings", "Risk bands and reminder timing. Defaults apply until you save your own.", "settings", false, settings, settings ? "Saved" : "Using the standard rules"),
                new SetupStep("METHODOLOGY", "Publish your methodology", "Your audit manual in requirements, so each engagement follows a version.", "settings", true, methodology > 0, methodology > 0 ? "A version is published" : "None published"),
                new SetupStep("PLAN", "Draft the annual plan", "Which areas are audited this year, and when.", "plans", true, plans > 0, plans + " plan" + (plans == 1 ? "" : "s") + " with entries"),
                new SetupStep("CAPACITY", "Set auditor days", "How many days each auditor has, so the plan can be checked against the team.", "plans", false, capacity > 0, capacity + " auditor" + (capacity == 1 ? "" : "s") + " with days"),
                new SetupStep("RETENTION", "Choose how long records are kept", "Seven years is used until you set it.", "settings", false, retention, retention ? "Saved" : "Using seven years"),
                new SetupStep("ENGAGEMENT", "Open the first engagement", "Where fieldwork, findings and reports happen.", "engagements", true, engagements > 0, engagements + " engagement" + (engagements == 1 ? "" : "s")));
        return new Setup(steps, SetupUsageRules.progress(steps.stream().map(s -> new SetupUsageRules.Step(s.key(), s.required(), s.done())).toList()));
    }

    @Transactional(readOnly = true)
    public Usage usage(TenantId tenant) {
        UUID t = tenant.getValue();
        Map<String, Integer> limits = new HashMap<>();
        jdbc.query("SELECT meter, soft_limit FROM audit_usage_limits WHERE tenant_id = ?", rs -> { limits.put(rs.getString(1), rs.getInt(2)); }, t);
        long active = count("SELECT count(*) FROM audit_engagements WHERE tenant_id = ? AND status <> 'CLOSED'", t);
        long auditors = count("SELECT count(DISTINCT a.user_id) FROM audit_engagement_assignments a JOIN audit_engagements e ON e.id = a.engagement_id WHERE a.tenant_id = ? AND e.status <> 'CLOSED'", t);
        long bytes = count("SELECT COALESCE(sum(file_size_bytes), 0) FROM audit_workpaper_files WHERE tenant_id = ?", t);
        long mb = (bytes + 1_048_575) / 1_048_576;
        long findings = count("SELECT count(*) FROM audit_findings WHERE tenant_id = ? AND status <> 'CLOSED'", t);
        List<Meter> meters = new ArrayList<>();
        for (Object[] m : new Object[][]{{"ENGAGEMENTS_ACTIVE", "Engagements not closed", active}, {"AUDITORS", "People on open engagements", auditors},
                {"WORKPAPER_MB", "Workpaper files (MB)", mb}, {"FINDINGS_OPEN", "Open findings", findings}}) {
            String k = (String) m[0]; long used = (Long) m[2]; Integer lim = limits.get(k);
            meters.add(new Meter(k, (String) m[1], used, lim, SetupUsageRules.meterStatus(used, lim)));
        }
        return new Usage(meters, "Limits only change how a meter is shown. Nothing is blocked when a limit is passed.");
    }

    /** A null limit clears it. */
    @Transactional
    public Usage setLimit(TenantId tenant, String meter, Integer limit, UUID by) {
        UUID t = tenant.getValue();
        String problem = SetupUsageRules.limitProblem(meter, limit);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, SetupUsageRules.INVALID_CODE);
        List<Integer> was = jdbc.queryForList("SELECT soft_limit FROM audit_usage_limits WHERE tenant_id = ? AND meter = ?", Integer.class, t, meter);
        if (limit == null) jdbc.update("DELETE FROM audit_usage_limits WHERE tenant_id = ? AND meter = ?", t, meter);
        else jdbc.update("INSERT INTO audit_usage_limits (tenant_id, meter, soft_limit, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id, meter) DO UPDATE SET soft_limit = EXCLUDED.soft_limit, updated_by = EXCLUDED.updated_by, updated_at = now()", t, meter, limit, by);
        trail.record(tenant, "AUDIT_USAGE_LIMIT_SET", "AUDIT_SETTINGS", t, Map.of("meter", meter, "limit", was.isEmpty() ? "none" : was.get(0).toString()), Map.of("meter", meter, "limit", limit == null ? "none" : limit.toString()));
        return usage(tenant);
    }
}
