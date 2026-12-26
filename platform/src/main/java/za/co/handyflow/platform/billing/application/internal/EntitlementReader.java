package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.Account;
import za.co.handyflow.platform.billing.domain.model.EntitlementFacts.ModuleRow;
import za.co.handyflow.platform.billing.domain.model.SubscriptionStatus;
import za.co.handyflow.platform.shared.EntitlementSnapshot;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads the rows a company's access depends on. Always for one tenant id. It never reads plan features, plan_modules or module_subscriptions. */
@Component
@RequiredArgsConstructor
class EntitlementReader {

    static final String TODAY = "(now() AT TIME ZONE 'Africa/Johannesburg')::date";

    static final String ACCOUNT_SQL = """
            SELECT t.status AS tenant_status, t.token_version, t.usage_tier,
                   s.status, s.pilot_ends_at, s.past_due_since, s.current_period_end, s.cancelled_at
              FROM tenants t LEFT JOIN subscriptions s ON s.tenant_id = t.id
             WHERE t.id = ?
            """;

    /** The price is the company's own approved or agreed tier price; without one, the catalogue price. */
    static final String MODULES_SQL = """
            SELECT tm.module_key, tm.status, tm.trial_ends_at, tm.access_until, tm.legacy_access,
                   COALESCE(cur.price_snapshot, mc.monthly_price, 0) AS price, cur.tier_code,
                   cur.effective_to IS NOT NULL OR EXISTS (
                       SELECT 1 FROM tenant_module_subscriptions n
                        WHERE n.tenant_id = tm.tenant_id AND n.module_key = tm.module_key AND n.effective_from > ${TODAY}) AS change_booked
              FROM tenant_modules tm
              LEFT JOIN module_catalogue mc ON mc.key = tm.module_key
              LEFT JOIN LATERAL (
                   SELECT s.tier_code, s.price_snapshot, s.effective_to FROM tenant_module_subscriptions s
                    WHERE s.tenant_id = tm.tenant_id AND s.module_key = tm.module_key AND s.effective_from <= ${TODAY}
                      AND (s.effective_to IS NULL OR s.effective_to > ${TODAY})
                    ORDER BY s.effective_from DESC LIMIT 1) cur ON TRUE
             WHERE tm.tenant_id = ?
            """.replace("${TODAY}", TODAY);

    /** The same modules without their tiers and prices, for when the full read fails. */
    static final String MODULES_ONLY_SQL = """
            SELECT module_key, status, trial_ends_at, access_until, legacy_access, 0 AS price, NULL AS tier_code, FALSE AS change_booked
              FROM tenant_modules WHERE tenant_id = ?
            """;

    static final String LIMITS_SQL = """
            SELECT DISTINCT ON (metric) metric, limit_value, provisional FROM usage_limits
             WHERE tier = ? AND effective_from <= ${TODAY} ORDER BY metric, version DESC
            """.replace("${TODAY}", TODAY);

    private final JdbcTemplate jdbc;

    EntitlementFacts read(UUID tenantId) { return read(tenantId, true); }

    /** Access only: modules count as unpriced, so it can never give the free core by mistake. */
    EntitlementFacts readAccessOnly(UUID tenantId) { return read(tenantId, false); }

    private record Head(String tenantStatus, long version, String usageTier, Account account) {}

    private EntitlementFacts read(UUID tenantId, boolean full) {
        List<Head> heads = jdbc.query(ACCOUNT_SQL, (rs, i) -> head(rs), tenantId);
        // A tenant that does not exist has nothing.
        if (heads.isEmpty()) return new EntitlementFacts(tenantId, null, 0, null, List.of(), null, Map.of());
        Head h = heads.get(0);
        List<ModuleRow> modules = jdbc.query(full ? MODULES_SQL : MODULES_ONLY_SQL, (rs, i) -> module(rs), tenantId);
        Map<String, EntitlementSnapshot.Limit> limits = new HashMap<>();
        if (h.usageTier() != null) {
            jdbc.query(LIMITS_SQL, rs -> { limits.put(rs.getString("metric"), new EntitlementSnapshot.Limit(rs.getInt("limit_value"), rs.getBoolean("provisional"))); }, h.usageTier());
        }
        return new EntitlementFacts(tenantId, h.tenantStatus(), h.version(), h.account(), modules, h.usageTier(), limits);
    }

    private static Head head(ResultSet rs) throws SQLException {
        String status = rs.getString("status");
        Account account = status == null ? null : new Account(SubscriptionStatus.valueOf(status), instant(rs, "pilot_ends_at"),
                instant(rs, "past_due_since"), instant(rs, "current_period_end"), instant(rs, "cancelled_at"));
        return new Head(rs.getString("tenant_status"), rs.getLong("token_version"), rs.getString("usage_tier"), account);
    }

    private static ModuleRow module(ResultSet rs) throws SQLException {
        BigDecimal price = rs.getBigDecimal("price");
        return new ModuleRow(rs.getString("module_key"), rs.getString("status"), instant(rs, "trial_ends_at"), instant(rs, "access_until"),
                rs.getBoolean("legacy_access"), price, rs.getString("tier_code"), rs.getBoolean("change_booked"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
