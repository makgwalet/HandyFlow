package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Which properties the signed-in staff user may see (PR-19). Empty = no restriction. Used to filter lists. */
@Service
@RequiredArgsConstructor
public class PropertyScopeService {

    private final JdbcTemplate jdbc;

    /** A piece of SQL that limits rows to the user's properties, and its arguments. Empty when the user has no limits. */
    public record Limit(String sql, List<Object> args) {}

    /** {@code leaseColumn} is the SQL column holding a lease id, for example "c.lease_id". The fragment starts and ends with a space (a space alone when there are no limits), so it is safe to put before a text block that begins with ORDER BY. */
    public Limit byLease(TenantId tenant, String leaseColumn) {
        List<UUID> only = allowed(tenant);
        if (only.isEmpty()) return new Limit(" ", List.of());
        String marks = za.co.handyflow.platform.property.domain.model.PropertyScopeRules.placeholders(only.size());
        return new Limit(" AND " + leaseColumn + " IN (SELECT ls.id FROM leases ls JOIN property_units pu ON pu.id = ls.unit_id WHERE pu.property_id IN (" + marks + ")) ", new java.util.ArrayList<Object>(only));
    }

    /** The properties this user is limited to, or an empty list for a user with no limits (or a request with no signed-in user). */
    public List<UUID> allowed(TenantId tenant) {
        UUID user;
        try {
            user = TenantContext.getCurrentUserId();
        } catch (RuntimeException e) {
            return List.of();
        }
        if (user == null) return List.of();
        return jdbc.queryForList("SELECT property_id FROM property_user_scope WHERE tenant_id = ? AND user_id = ?", UUID.class, tenant.getValue(), user);
    }
}
