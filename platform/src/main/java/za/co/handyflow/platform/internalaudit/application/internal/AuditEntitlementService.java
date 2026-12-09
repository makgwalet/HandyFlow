package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementRules.Mode;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementRules.Tier;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/**
 * Internal Audit tier and limits (G17). The tier itself is a row in the generic module tier book (assigned by a platform administrator through the existing module
 * tier endpoints); this service reads it, measures usage on the same figures as the usage meters, and, only when enforcement is ENFORCE, refuses to add
 * something new past a limit. It never blocks reading or keeping anything that exists. A business with no tier has no limits, exactly as before.
 */
@Service
@RequiredArgsConstructor
public class AuditEntitlementService implements za.co.handyflow.platform.shared.TierLimitGate {
    static final String MODULE = "internal-audit";
    private static final long MB = 1_048_576L;

    public record Limit(String key, String label, Integer limit, long used, String status) {}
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
            for (String k : AuditEntitlementRules.KEYS) l.add(new Limit(k, AuditEntitlementRules.LABEL.get(k), null, used.get(k), "NO_LIMIT"));
            return new View(null, null, mode.name(), l, null, null, false, "No tier is assigned, so nothing is limited.");
        }
        Map<String, Integer> limits = limitsOf(tier);
        List<Limit> out = new ArrayList<>();
        boolean warn = false;
        for (String k : AuditEntitlementRules.KEYS) {
            Integer lim = limits.get(k);
            String st = AuditEntitlementRules.status(used.get(k), lim);
            if (!st.equals("OK") && !st.equals("NO_LIMIT")) warn = true;
            out.add(new Limit(k, AuditEntitlementRules.LABEL.get(k), lim, used.get(k), st));
        }
        List<Map<String, Object>> t1 = jdbc.queryForList("SELECT name, sort_order FROM module_tiers WHERE module_key = ? AND tier_code = ?", MODULE, tier);
        String name = (String) t1.get(0).get("name");
        int sort = (Integer) t1.get(0).get("sort_order");
        List<Tier> all = new ArrayList<>();
        jdbc.query("SELECT t.tier_code, t.sort_order FROM module_tiers t WHERE t.module_key = ? AND t.active", rs -> { all.add(new Tier(rs.getString(1), rs.getInt(2), limitsOf(rs.getString(1)))); }, MODULE);
        String up = warn ? AuditEntitlementRules.nextTierThatFits(sort, all, used) : null;
        Price price = jdbc.query("SELECT amount, approved FROM module_tier_prices WHERE module_key = ? AND tier_code = ? AND billing_period = 'MONTHLY' AND effective_from <= CURRENT_DATE ORDER BY effective_from DESC LIMIT 1",
                rs -> rs.next() ? new Price(rs.getBigDecimal(1), rs.getBoolean(2)) : null, MODULE, tier);
        String note = switch (mode) {
            case OFF -> "Limits are shown for information. Nothing is blocked.";
            case MONITOR -> "Limits are watched and warned on. Nothing is blocked.";
            case ENFORCE -> "At a limit, new people, legal entities, active engagements and uploads are refused. Everything you already have stays readable and is never archived or deleted.";
        };
        return new View(tier, name, mode.name(), out, price, up, warn, note);
    }

    /** Refuses adding {@code adding} of a counted thing past the tier's limit, only when enforcement is ENFORCE. In MONITOR the overshoot is only noted in the audit trail. */
    public void requireRoom(TenantId tenant, String key, long adding) { requireRoom(tenant, key, adding, null); }

    /** {@code usedOverride}, when given, replaces the measured usage (invitations also count people who have been invited but not yet joined). */
    private void requireRoom(TenantId tenant, String key, long adding, Long usedOverride) {
        UUID t = tenant.getValue();
        Mode mode = mode(t);
        if (mode == Mode.OFF) return;
        String tier = tierCode(t);
        if (tier == null) return;
        Integer limit = limitsOf(tier).get(key);
        long used = usedOverride != null ? usedOverride : usage(t).get(key);
        if (!AuditEntitlementRules.wouldExceed(used, adding, limit)) return;
        if (mode == Mode.MONITOR) {
            trail.record(tenant, "AUDIT_TIER_LIMIT_PASSED", "AUDIT_ENTITLEMENT", t, Map.of("limit", key), Map.of("limit", String.valueOf(limit), "used", used, "tier", tier));
            return;
        }
        String name = jdbc.queryForObject("SELECT name FROM module_tiers WHERE module_key = ? AND tier_code = ?", String.class, MODULE, tier);
        throw new HandyFlowException(AuditEntitlementRules.refusal(mode, key, used, adding, limit, name), HttpStatus.CONFLICT, "AUDIT_TIER_LIMIT");
    }

    /** The storage check for an incoming file, in bytes (rounded up to whole MB, which errs towards the limit). */
    public void requireStorage(TenantId tenant, long incomingBytes) {
        requireRoom(tenant, AuditEntitlementRules.STORAGE, Math.max(1, (incomingBytes + MB - 1) / MB));
    }

    @Override
    public void requireRoomForLegalEntity(TenantId tenant) { requireRoom(tenant, AuditEntitlementRules.ENTITIES, 1); }

    /** An invitation counts only when its role gives Internal Audit access; people already invited and waiting count as taking a place. */
    @Override
    public void requireRoomForInvitation(TenantId tenant, UUID roleId) {
        if (roleId == null || !grantsAudit(roleId)) return;
        requireRoom(tenant, AuditEntitlementRules.USERS, 1, usedWithWaiting(tenant.getValue()));
    }

    /** People with access plus people invited into a role that gives access and not yet joined. */
    private long usedWithWaiting(UUID t) {
        long waiting = count("SELECT count(*) FROM user_invitations i WHERE i.tenant_id = ? AND i.status = 'PENDING' AND i.expires_at > now() AND EXISTS (SELECT 1 FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = i.role_id AND p.name LIKE 'AUDIT\\_%')", t);
        return usage(t).get(AuditEntitlementRules.USERS) + waiting;
    }

    /** Giving an existing person a role that carries Internal Audit access takes a place unless they already have access through another role. */
    @Override
    public void requireRoomForRoleChange(TenantId tenant, UUID userId, UUID newRoleId) {
        if (newRoleId == null || userId == null || !grantsAudit(newRoleId)) return;
        Long has = jdbc.queryForObject("SELECT count(*) FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ? AND p.name LIKE 'AUDIT\\_%'", Long.class, userId);
        if (has != null && has > 0) return;
        requireRoom(tenant, AuditEntitlementRules.USERS, 1, usedWithWaiting(tenant.getValue()));
    }

    /** Adding Internal Audit permissions to a role gives every active person in it, who has no access yet, a place. */
    @Override
    public void requireRoomForRolePermissions(TenantId tenant, UUID roleId, java.util.Set<String> added) {
        if (roleId == null || added == null || added.stream().noneMatch(n -> n != null && n.startsWith("AUDIT_"))) return;
        UUID t = tenant.getValue();
        Long gain = jdbc.queryForObject("SELECT count(*) FROM users u JOIN user_roles ur ON ur.user_id = u.id WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND ur.role_id = ? AND NOT EXISTS (SELECT 1 FROM user_roles r2 JOIN role_permissions rp ON rp.role_id = r2.role_id JOIN permissions p ON p.id = rp.permission_id WHERE r2.user_id = u.id AND p.name LIKE 'AUDIT\\_%')", Long.class, t, roleId);
        if (gain == null || gain == 0) return;
        requireRoom(tenant, AuditEntitlementRules.USERS, gain, usedWithWaiting(t));
    }

    private boolean grantsAudit(UUID roleId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id WHERE rp.role_id = ? AND p.name LIKE 'AUDIT\\_%'", Long.class, roleId);
        return n != null && n > 0;
    }

    public View setEnforcement(TenantId tenant, String enforcement, UUID by) {
        UUID t = tenant.getValue();
        Mode m;
        try { m = AuditEntitlementRules.parse(enforcement); } catch (IllegalArgumentException e) { throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "AUDIT_ENTITLEMENT_INVALID"); }
        Mode was = mode(t);
        jdbc.update("INSERT INTO audit_entitlement_settings (tenant_id, enforcement, updated_by, updated_at) VALUES (?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enforcement = EXCLUDED.enforcement, updated_by = EXCLUDED.updated_by, updated_at = now()", t, m.name(), by);
        trail.record(tenant, "AUDIT_ENTITLEMENT_MODE_CHANGED", "AUDIT_ENTITLEMENT", t, Map.of("enforcement", was.name()), Map.of("enforcement", m.name()));
        return view(tenant);
    }

    private Mode mode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT enforcement FROM audit_entitlement_settings WHERE tenant_id = ?", String.class, t);
        return r.isEmpty() ? Mode.OFF : AuditEntitlementRules.parse(r.get(0));
    }

    /** Mirrors the module tier service: the tier in force today for the module, or null. */
    private String tierCode(UUID t) {
        List<String> r = jdbc.queryForList("SELECT tier_code FROM tenant_module_subscriptions WHERE tenant_id = ? AND module_key = ? AND effective_from <= CURRENT_DATE AND (effective_to IS NULL OR effective_to > CURRENT_DATE) ORDER BY effective_from DESC LIMIT 1", String.class, t, MODULE);
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, Integer> limitsOf(String tier) {
        Map<String, Integer> m = new HashMap<>();
        jdbc.query("SELECT limit_key, limit_value FROM audit_tier_limits WHERE tier_code = ?", rs -> { m.put(rs.getString(1), (Integer) rs.getObject(2)); }, tier);
        return m;
    }

    /** The same figures as the usage meters where they overlap; people means active users who hold any Internal Audit permission through a role. */
    Map<String, Long> usage(UUID t) {
        Map<String, Long> u = new HashMap<>();
        u.put(AuditEntitlementRules.USERS, count("SELECT count(DISTINCT u.id) FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name LIKE 'AUDIT\\_%'", t));
        u.put(AuditEntitlementRules.ENTITIES, count("SELECT count(*) FROM legal_entities WHERE tenant_id = ? AND status = 'ACTIVE'", t));
        u.put(AuditEntitlementRules.ENGAGEMENTS, count("SELECT count(*) FROM audit_engagements WHERE tenant_id = ? AND status IN ('FIELDWORK', 'REPORTING')", t));
        long bytes = count("SELECT COALESCE(sum(file_size_bytes), 0) FROM audit_workpaper_files WHERE tenant_id = ?", t);
        u.put(AuditEntitlementRules.STORAGE, (bytes + MB - 1) / MB);
        return u;
    }

    private long count(String sql, UUID t) { Long n = jdbc.queryForObject(sql, Long.class, t); return n == null ? 0 : n; }
}
