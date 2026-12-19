package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Decides which clients the signed-in person may see (audit BRK-12). Off by default: with the company switch off nothing is limited.
 * With it on, an admin sees every client and everyone else sees only the clients where they are the adviser. Something outside the
 * client's reach answers "not found", so a restricted person cannot tell it exists.
 */
@Service
@RequiredArgsConstructor
public class InsBrokAccessService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public boolean scopeOn(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList(
                "SELECT adviser_scope_on FROM insbrok_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    /** The adviser the lists must be limited to, or null when nothing is limited. */
    @Transactional(readOnly = true)
    public UUID restrictedTo(TenantId tenantId) {
        if (!scopeOn(tenantId) || isAdmin()) return null;
        return currentUser();
    }

    /** Throws "not found" when the person may not see this client's records. */
    @Transactional(readOnly = true)
    public void requireClient(TenantId tenantId, UUID clientId) {
        UUID adviser = restrictedTo(tenantId);
        if (adviser == null) return;
        List<UUID> rows = jdbc.queryForList(
                "SELECT adviser_user_id FROM insbrok_clients WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), clientId);
        UUID owner = rows.isEmpty() ? null : rows.get(0);
        if (rows.isEmpty() || !InsBrokRules.canSeeClient(true, false, adviser, owner)) {
            throw new ResourceNotFoundException("InsBrokClient", String.valueOf(clientId));
        }
    }

    /** Throws a refusal unless the signed-in person is an admin. */
    public static void requireAdmin(String what) {
        if (!isAdmin()) throw new org.springframework.security.access.AccessDeniedException(what);
    }

    /** Insurer statements and matching cover every client, so while adviser access is on they are for admins only. */
    @Transactional(readOnly = true)
    public void requireUnrestricted(TenantId tenantId) {
        if (restrictedTo(tenantId) != null) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Insurer statements are for admins while adviser access is switched on.");
        }
    }

    /** The signed-in person, or null when there is none (a scheduled job or a support session). */
    public static UUID currentUser() {
        try {
            return TenantContext.getCurrentUserId();
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /** Whether the signed-in person is a brokerage admin. */
    public static boolean isAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "INSURANCEBROKERAGE_ADMIN".equals(a.getAuthority()));
    }
}
