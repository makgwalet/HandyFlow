package za.co.handyflow.platform.projects.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.projects.application.internal.ProjectsEntitlementRules.Mode;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/**
 * Projects tier and limits. The tier is a row in the generic module tier book (assigned by a platform administrator through the existing module tier
 * endpoints); this reads it and measures usage. Only when enforcement is ENFORCE does it refuse to activate a project past the limit. A business
 * with no tier has no limits, as before. No tier, price or limit is shipped: a platform administrator defines them.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectsEntitlementService {
    static final String MODULE = "projects";

    public record Limit(String key, String label, Integer limit, long used, String status, boolean enforced, BigDecimal extraUnitPrice, BigDecimal extraCharge) {}
    public record Price(BigDecimal monthlyExclVat, boolean approved) {}
    public record View(String tier, String tierName, String enforcement, List<Limit> limits, Price price, boolean warning, String note) {}

    private final JdbcTemplate jdbc;

    public View view(TenantId tenant) {
        UUID t = tenant.getValue();
        Mode mode = mode(t);
        String tier = tierCode(t);
        Map<String, Long> used = usage(t);
        List<Limit> out = new ArrayList<>();
        if (tier == null) {
            for (String k : ProjectsEntitlementRules.KEYS) out.add(new Limit(k, ProjectsEntitlementRules.LABEL.get(k), null, used.get(k), "NO_LIMIT", false, null, BigDecimal.ZERO));
            return new View(null, null, mode.name(), out, null, false, "No tier is assigned, so nothing is limited.");
        }
        Map<String, Integer> limits = new HashMap<>();
        Map<String, BigDecimal> extras = new HashMap<>();
        jdbc.query("SELECT limit_key, limit_value, extra_unit_price FROM projects_tier_limits WHERE tier_code = ?", rs -> { limits.put(rs.getString(1), (Integer) rs.getObject(2)); extras.put(rs.getString(1), rs.getBigDecimal(3)); }, tier);
        boolean warn = false;
        for (String k : ProjectsEntitlementRules.KEYS) {
            Integer lim = limits.get(k);
            String st = ProjectsEntitlementRules.status(used.get(k), lim);
            if (!st.equals("OK") && !st.equals("NO_LIMIT")) warn = true;
            out.add(new Limit(k, ProjectsEntitlementRules.LABEL.get(k), lim, used.get(k), st, ProjectsEntitlementRules.REFUSABLE.contains(k), extras.get(k), ProjectsEntitlementRules.extraCharge(used.get(k), lim, extras.get(k))));
        }
        List<String> names = jdbc.queryForList("SELECT name FROM module_tiers WHERE module_key = ? AND tier_code = ?", String.class, MODULE, tier);
        Price price = jdbc.query("SELECT amount, approved FROM module_tier_prices WHERE module_key = ? AND tier_code = ? AND billing_period = 'MONTHLY' AND effective_from <= CURRENT_DATE ORDER BY effective_from DESC LIMIT 1",
                rs -> rs.next() ? new Price(rs.getBigDecimal(1), rs.getBoolean(2)) : null, MODULE, tier);
        String note = switch (mode) {
            case OFF -> "Allowances are shown for information. Nothing is blocked or billed.";
            case MONITOR -> "Limits are watched and warned on. Nothing is blocked.";
            case ENFORCE -> "At the allowance, activating another project is refused. Internal users are counted but never refused. Everything you already have stays as it is.";
        };
        return new View(tier, names.isEmpty() ? tier : names.get(0), mode.name(), out, price, warn, note);
    }

    /** Refuses activating a project past the tier's limit, only when enforcement is ENFORCE. In MONITOR the overshoot is only logged. */
    public void requireRoomFor(TenantId tenant, String key, long adding) {
        UUID t = tenant.getValue();
        Mode mode = mode(t);
        if (mode == Mode.OFF || !ProjectsEntitlementRules.REFUSABLE.contains(key)) return;
        String tier = tierCode(t);
        if (tier == null) return;
        List<Integer> lims = jdbc.query("SELECT limit_value FROM projects_tier_limits WHERE tier_code = ? AND limit_key = ?", (rs, i) -> (Integer) rs.getObject(1), tier, key);
        Integer limit = lims.isEmpty() ? null : lims.get(0);
        long used = usage(t).get(key);
        if (!ProjectsEntitlementRules.wouldExceed(used, adding, limit)) return;
        if (mode == Mode.MONITOR) {
            log.warn("[Projects] tier limit passed tenant={} limit={} used={} tier={}", t, key, used, tier);
            return;
        }
        List<String> names = jdbc.queryForList("SELECT name FROM module_tiers WHERE module_key = ? AND tier_code = ?", String.class, MODULE, tier);
        throw new HandyFlowException(ProjectsEntitlementRules.refusal(mode, key, used, adding, limit, names.isEmpty() ? tier : names.get(0)), HttpStatus.CONFLICT, "PROJECTS_TIER_LIMIT");
    }

    @Transactional
    public View setEnforcement(TenantId tenant, String enforcement, UUID by) {
        Mode m;
        try { m = ProjectsEntitlementRules.parse(enforcement); } catch (IllegalArgumentException e) { throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "PROJECTS_ENTITLEMENT_INVALID"); }
        jdbc.update("INSERT INTO projects_entitlement_settings (tenant_id, enforcement, updated_by, updated_at) VALUES (?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enforcement = EXCLUDED.enforcement, updated_by = EXCLUDED.updated_by, updated_at = now()",
                tenant.getValue(), m.name(), by);
        log.info("[Projects] entitlement mode set tenant={} mode={} by={}", tenant.getValue(), m, by);
        return view(tenant);
    }

    /** Defines a tier in the generic tier book. Nothing is priced or limited by this. */
    @Transactional
    public void defineTier(String code, String name, int sortOrder) {
        String problem = ProjectsEntitlementRules.tierCodeProblem(code, name);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PROJECTS_TIER_INVALID");
        jdbc.update("INSERT INTO module_tiers (module_key, tier_code, name, sort_order) VALUES (?, ?, ?, ?) ON CONFLICT (module_key, tier_code) DO UPDATE SET name = EXCLUDED.name, sort_order = EXCLUDED.sort_order",
                MODULE, code, name.trim(), sortOrder);
    }

    /** Sets one limit of a tier. A null value means no limit. */
    @Transactional
    public void setLimit(String tierCode, String key, Integer value, BigDecimal extraUnitPrice) {
        String problem = ProjectsEntitlementRules.limitProblem(key, value, extraUnitPrice);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "PROJECTS_LIMIT_INVALID");
        Integer known = jdbc.queryForObject("SELECT count(*) FROM module_tiers WHERE module_key = ? AND tier_code = ?", Integer.class, MODULE, tierCode);
        if (known == null || known == 0) throw new HandyFlowException("That tier is not defined yet.", HttpStatus.NOT_FOUND, "PROJECTS_TIER_UNKNOWN");
        jdbc.update("INSERT INTO projects_tier_limits (tier_code, limit_key, limit_value, extra_unit_price) VALUES (?, ?, ?, ?) ON CONFLICT (tier_code, limit_key) DO UPDATE SET limit_value = EXCLUDED.limit_value, extra_unit_price = EXCLUDED.extra_unit_price",
                tierCode, key, value, extraUnitPrice);
    }

    private Mode mode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT enforcement FROM projects_entitlement_settings WHERE tenant_id = ?", String.class, t);
        return r.isEmpty() ? Mode.OFF : ProjectsEntitlementRules.parse(r.get(0));
    }

    /** The tier in force today for the module, or null. */
    private String tierCode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT tier_code FROM tenant_module_subscriptions WHERE tenant_id = ? AND module_key = ? AND effective_from <= CURRENT_DATE AND (effective_to IS NULL OR effective_to > CURRENT_DATE) ORDER BY effective_from DESC LIMIT 1", String.class, t, MODULE);
        return r.isEmpty() ? null : r.get(0);
    }

    Map<String, Long> usage(UUID t) {
        Map<String, Long> u = new HashMap<>();
        u.put(ProjectsEntitlementRules.ACTIVE_PROJECTS, count("SELECT count(*) FROM projects WHERE tenant_id = ? AND status = 'ACTIVE'", t));
        u.put(ProjectsEntitlementRules.INTERNAL_USERS, count("SELECT count(DISTINCT m.user_id) FROM project_members m JOIN projects p ON p.id = m.project_id WHERE m.tenant_id = ? AND p.status NOT IN ('CLOSED', 'CANCELLED')", t));
        return u;
    }

    private long count(String sql, UUID t) { Long n = jdbc.queryForObject(sql, Long.class, t); return n == null ? 0 : n; }
}
