package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Client-level access in Bookkeeping (audit B10). Staff with BOOKKEEPING_ALL_CLIENTS see every client; everyone else sees
 * the clients they are assigned to. Used by a request filter for every URL that names a client or one of its records, and by
 * services for lists and for requests that carry the client in the body.
 */
@Service
@RequiredArgsConstructor
public class BkClientAccessService {

    public static final String ALL_CLIENTS = "BOOKKEEPING_ALL_CLIENTS";

    private final JdbcTemplate jdbc;

    public boolean seesAll() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a != null && a.getAuthorities().stream().anyMatch(g -> ALL_CLIENTS.equals(g.getAuthority()));
    }

    public Set<UUID> assigned(TenantId tenantId, UUID userId) {
        if (userId == null) return Set.of();
        return new HashSet<>(jdbc.queryForList(
                "SELECT DISTINCT client_id FROM bk_client_assignments WHERE tenant_id = ? AND user_id = ?",
                UUID.class, tenantId.getValue(), userId));
    }

    /** The client ids the signed-in person is limited to, or null when they see every client. */
    public Set<UUID> limitedTo(TenantId tenantId) {
        return seesAll() ? null : assigned(tenantId, currentUser());
    }

    /** Throws unless the signed-in person may work with this client. */
    public void require(TenantId tenantId, UUID clientId) {
        if (!inTenant(tenantId, clientId)) throw new ResourceNotFoundException("BkClient", String.valueOf(clientId));
        if (seesAll()) return;
        if (!BkClientAccessRules.canAccess(false, assigned(tenantId, currentUser()), clientId)) {
            throw new HandyFlowException(BkClientAccessRules.denied(), HttpStatus.FORBIDDEN, "CLIENT_NOT_ASSIGNED");
        }
    }

    /** For a URL naming a record (a period, a journal ...): check the client it belongs to. Unknown records pass through to a 404. */
    public void requireForRecord(TenantId tenantId, String resource, UUID recordId) {
        String table = BkClientAccessRules.RESOURCE_TABLES.get(resource); // fixed list, never user text
        if (table == null) return;
        List<UUID> r = jdbc.queryForList("SELECT client_id FROM " + table + " WHERE tenant_id = ? AND id = ?",
                UUID.class, tenantId.getValue(), recordId);
        if (r.isEmpty()) return;
        require(tenantId, r.get(0));
    }

    public <T> List<T> visible(TenantId tenantId, List<T> items, Function<T, UUID> clientOf) {
        Set<UUID> limit = limitedTo(tenantId);
        return limit == null ? items : BkClientAccessRules.visible(false, limit, items, clientOf);
    }

    boolean inTenant(TenantId tenantId, UUID clientId) {
        if (clientId == null) return false;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM bk_clients WHERE id = ? AND tenant_id = ?", Integer.class, clientId, tenantId.getValue());
        return n != null && n > 0;
    }

    private static UUID currentUser() {
        try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }
}
