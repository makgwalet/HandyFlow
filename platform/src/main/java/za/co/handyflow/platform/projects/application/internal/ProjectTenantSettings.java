package za.co.handyflow.platform.projects.application.internal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.projects.application.internal.ProjectRuleSettingsRules.Overrides;
import za.co.handyflow.platform.projects.application.internal.ProjectRuleSettingsRules.Values;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Per-company project rules (table project_settings), kept for 30 seconds so a busy page does not add a query per row. */
@Component
public class ProjectTenantSettings {

    private static final Duration KEEP = Duration.ofSeconds(30);
    private record Cached(Values values, long at) {}

    private final JdbcTemplate jdbc;
    private final Values defaults;
    private final Map<UUID, Cached> cache = new ConcurrentHashMap<>();

    public ProjectTenantSettings(JdbcTemplate jdbc,
            @Value("${app.projects.require-approval-gate:false}") boolean gate,
            @Value("${app.projects.allow-self-approval:true}") boolean selfProjects,
            @Value("${app.projects.change-orders.allow-self-approval:true}") boolean selfChanges,
            @Value("${app.projects.documents.allow-self-approval:true}") boolean selfDocs,
            @Value("${app.projects.schedule.working-days:MON,TUE,WED,THU,FRI}") String workingDays,
            @Value("${app.projects.change-orders.default-markup-pct:0}") java.math.BigDecimal markupPct) {
        this.jdbc = jdbc;
        this.defaults = new Values(gate, selfProjects, selfChanges, selfDocs, workingDays, markupPct);
    }

    public Values defaults() { return defaults; }

    public Values forTenant(UUID tenantId) {
        long now = System.nanoTime();
        Cached c = cache.get(tenantId);
        if (c != null && now - c.at < KEEP.toNanos()) return c.values;
        List<Overrides> rows = jdbc.query("""
                SELECT require_approval_gate, allow_self_approval_projects, allow_self_approval_changes,
                       allow_self_approval_documents, working_days, default_markup_pct FROM project_settings WHERE tenant_id = ?""",
                (rs, i) -> new Overrides((Boolean) rs.getObject(1), (Boolean) rs.getObject(2), (Boolean) rs.getObject(3),
                        (Boolean) rs.getObject(4), rs.getString(5), rs.getBigDecimal(6)), tenantId);
        Values v = ProjectRuleSettingsRules.resolve(rows.isEmpty() ? null : rows.get(0), defaults);
        cache.put(tenantId, new Cached(v, now));
        return v;
    }

    /** The company's own choices, saved in full. working_days is checked and tidied first. */
    public Values save(UUID tenantId, Values v) {
        String days = ProjectRuleSettingsRules.normaliseWorkingDays(v.workingDays());
        java.math.BigDecimal markup = ProjectRuleSettingsRules.checkMarkup(v.defaultMarkupPct());
        jdbc.update("""
                INSERT INTO project_settings (tenant_id, require_approval_gate, allow_self_approval_projects, allow_self_approval_changes,
                                              allow_self_approval_documents, working_days, default_markup_pct, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET require_approval_gate = EXCLUDED.require_approval_gate,
                    allow_self_approval_projects = EXCLUDED.allow_self_approval_projects,
                    allow_self_approval_changes = EXCLUDED.allow_self_approval_changes,
                    allow_self_approval_documents = EXCLUDED.allow_self_approval_documents,
                    working_days = EXCLUDED.working_days, default_markup_pct = EXCLUDED.default_markup_pct, updated_at = now()
                """, tenantId, v.requireApprovalGate(), v.allowSelfApprovalProjects(), v.allowSelfApprovalChanges(),
                v.allowSelfApprovalDocuments(), days, markup);
        Values saved = new Values(v.requireApprovalGate(), v.allowSelfApprovalProjects(), v.allowSelfApprovalChanges(),
                v.allowSelfApprovalDocuments(), days, markup);
        cache.put(tenantId, new Cached(saved, System.nanoTime()));
        return saved;
    }
}
