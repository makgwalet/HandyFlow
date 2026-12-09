package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.application.internal.BkEntitlementRules.Mode;
import za.co.handyflow.platform.bookkeeping.application.internal.BkEntitlementRules.Tier;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/**
 * Bookkeeping tier and limits (D4). The tier is a row in the generic module tier book (assigned by a platform administrator through the existing module tier
 * endpoints); this service reads it and measures usage. Only when enforcement is ENFORCE does it refuse to add or reactivate a client file past the limit; it never
 * blocks reading or keeping anything that exists. A business with no tier has no limits, exactly as before.
 * <p>
 * People with Bookkeeping access are counted and shown but never refused: refusing them needs the shared TierLimitGate hook, which Internal Audit already
 * implements, and a second implementation would stop the application starting. Making that hook handle several modules is a separate, shared change.
 */
@Service
@RequiredArgsConstructor
public class BkEntitlementService {
    static final String MODULE = "bookkeeping";

    public record Limit(String key, String label, Integer limit, long used, String status, boolean enforced, BigDecimal extraUnitPrice, BigDecimal extraCharge) {}
    public record Price(BigDecimal monthlyExclVat, boolean approved) {}
    public record View(String tier, String tierName, String enforcement, List<Limit> limits, Price price, String upgradeTo, boolean warning, String note) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public View view(TenantId tenant) {
        UUID t = tenant.getValue();
        Mode mode = mode(t);
        String tier = tierCode(t);
        Map<String, Long> used = usage(t);
        if (tier == null) {
            List<Limit> l = new ArrayList<>();
            for (String k : BkEntitlementRules.KEYS) l.add(new Limit(k, BkEntitlementRules.LABEL.get(k), null, used.get(k), "NO_LIMIT", false, null, BigDecimal.ZERO));
            return new View(null, null, mode.name(), l, null, null, false, "No tier is assigned, so nothing is limited.");
        }
        Map<String, Integer> limits = limitsOf(tier);
        Map<String, BigDecimal> extras = extrasOf(tier);
        List<Limit> out = new ArrayList<>();
        boolean warn = false;
        for (String k : BkEntitlementRules.KEYS) {
            Integer lim = limits.get(k);
            String st = BkEntitlementRules.status(used.get(k), lim);
            if (!st.equals("OK") && !st.equals("NO_LIMIT")) warn = true;
            out.add(new Limit(k, BkEntitlementRules.LABEL.get(k), lim, used.get(k), st, BkEntitlementRules.CLIENT_FILES.equals(k), extras.get(k), BkEntitlementRules.extraCharge(used.get(k), lim, extras.get(k))));
        }
        List<Map<String, Object>> t1 = jdbc.queryForList("SELECT name, sort_order FROM module_tiers WHERE module_key = ? AND tier_code = ?", MODULE, tier);
        String name = t1.isEmpty() ? tier : (String) t1.get(0).get("name");
        int sort = t1.isEmpty() ? 0 : (Integer) t1.get(0).get("sort_order");
        List<Tier> all = new ArrayList<>();
        jdbc.query("SELECT t.tier_code, t.sort_order FROM module_tiers t WHERE t.module_key = ? AND t.active", rs -> { all.add(new Tier(rs.getString(1), rs.getInt(2), limitsOf(rs.getString(1)))); }, MODULE);
        String up = warn ? BkEntitlementRules.nextTierThatFits(sort, all, used) : null;
        Price price = jdbc.query("SELECT amount, approved FROM module_tier_prices WHERE module_key = ? AND tier_code = ? AND billing_period = 'MONTHLY' AND effective_from <= CURRENT_DATE ORDER BY effective_from DESC LIMIT 1",
                rs -> rs.next() ? new Price(rs.getBigDecimal(1), rs.getBoolean(2)) : null, MODULE, tier);
        String note = switch (mode) {
            case OFF -> "Allowances are shown for information, with what the extras would cost. Nothing is blocked or billed.";
            case MONITOR -> "Limits are watched and warned on. Nothing is blocked.";
            case ENFORCE -> "At the included client file allowance, adding or reactivating a client file is refused (a hard cap; the tier table prices extras instead, so ENFORCE is only for a practice that wants a cap). Everything you already have stays readable and is never archived or deleted. The number of people is shown but not enforced.";
        };
        return new View(tier, name, mode.name(), out, price, up, warn, note);
    }

    /** Refuses adding {@code adding} active client files past the tier's limit, only when enforcement is ENFORCE. In MONITOR the overshoot is only noted in the audit trail. */
    public void requireRoomForClientFile(TenantId tenant, long adding) {
        UUID t = tenant.getValue();
        Mode mode = mode(t);
        if (mode == Mode.OFF) return;
        String tier = tierCode(t);
        if (tier == null) return;
        Integer limit = limitsOf(tier).get(BkEntitlementRules.CLIENT_FILES);
        long used = usage(t).get(BkEntitlementRules.CLIENT_FILES);
        if (!BkEntitlementRules.wouldExceed(used, adding, limit)) return;
        if (mode == Mode.MONITOR) {
            trail.record(tenant, "BK_TIER_LIMIT_PASSED", "BK_ENTITLEMENT", t, Map.of("limit", BkEntitlementRules.CLIENT_FILES), Map.of("limit", String.valueOf(limit), "used", used, "tier", tier));
            return;
        }
        List<String> names = jdbc.queryForList("SELECT name FROM module_tiers WHERE module_key = ? AND tier_code = ?", String.class, MODULE, tier);
        throw new HandyFlowException(BkEntitlementRules.refusal(mode, BkEntitlementRules.CLIENT_FILES, used, adding, limit, names.isEmpty() ? tier : names.get(0)), HttpStatus.CONFLICT, "BK_TIER_LIMIT");
    }

    public View setEnforcement(TenantId tenant, String enforcement, UUID by) {
        UUID t = tenant.getValue();
        Mode m;
        try { m = BkEntitlementRules.parse(enforcement); } catch (IllegalArgumentException e) { throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "BK_ENTITLEMENT_INVALID"); }
        Mode was = mode(t);
        jdbc.update("INSERT INTO bk_entitlement_settings (tenant_id, enforcement, updated_by, updated_at) VALUES (?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enforcement = EXCLUDED.enforcement, updated_by = EXCLUDED.updated_by, updated_at = now()", t, m.name(), by);
        trail.record(tenant, "BK_ENTITLEMENT_MODE_CHANGED", "BK_ENTITLEMENT", t, Map.of("enforcement", was.name()), Map.of("enforcement", m.name()));
        return view(tenant);
    }

    private Mode mode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT enforcement FROM bk_entitlement_settings WHERE tenant_id = ?", String.class, t);
        return r.isEmpty() ? Mode.OFF : BkEntitlementRules.parse(r.get(0));
    }

    /** The tier in force today for the module, as the module tier service reads it, or null. */
    private String tierCode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT tier_code FROM tenant_module_subscriptions WHERE tenant_id = ? AND module_key = ? AND effective_from <= CURRENT_DATE AND (effective_to IS NULL OR effective_to > CURRENT_DATE) ORDER BY effective_from DESC LIMIT 1", String.class, t, MODULE);
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, Integer> limitsOf(String tier) {
        Map<String, Integer> m = new HashMap<>();
        jdbc.query("SELECT limit_key, limit_value FROM bk_tier_limits WHERE tier_code = ?", rs -> { m.put(rs.getString(1), (Integer) rs.getObject(2)); }, tier);
        return m;
    }

    private Map<String, BigDecimal> extrasOf(String tier) {
        Map<String, BigDecimal> m = new HashMap<>();
        jdbc.query("SELECT limit_key, extra_unit_price FROM bk_tier_limits WHERE tier_code = ?", rs -> { m.put(rs.getString(1), rs.getBigDecimal(2)); }, tier);
        return m;
    }

    /** Client files are active, not deleted. People are active users holding any Bookkeeping permission through a role (client portal users are a separate table and not counted). */
    Map<String, Long> usage(UUID t) {
        Map<String, Long> u = new HashMap<>();
        u.put(BkEntitlementRules.CLIENT_FILES, count("SELECT count(*) FROM bk_clients WHERE tenant_id = ? AND deleted_at IS NULL AND status = 'ACTIVE'", t));
        u.put(BkEntitlementRules.USERS, count("SELECT count(DISTINCT u.id) FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name LIKE 'BOOKKEEPING\\_%'", t));
        return u;
    }

    private long count(String sql, UUID t) { Long n = jdbc.queryForObject(sql, Long.class, t); return n == null ? 0 : n; }
}
