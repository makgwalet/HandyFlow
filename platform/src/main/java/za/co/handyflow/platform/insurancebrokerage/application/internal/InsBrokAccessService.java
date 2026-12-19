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
import java.util.Map;
import java.util.UUID;

/**
 * Decides which clients the signed-in person may see (audit BRK-12). Two optional company switches, both off by default: adviser access
 * (see only the clients you look after) and branch access (see only the clients in your branch). With both on, both limits apply. An admin
 * and anyone holding INSURANCEBROKERAGE_VIEW_ALL see every client. Something outside the person's reach answers "not found", so they cannot
 * tell it exists. A person with no branch, while branch access is on, sees no clients.
 */
@Service
@RequiredArgsConstructor
public class InsBrokAccessService {

    /** What a person is limited to: a null adviser or branch means that limit is not applied. */
    public record ClientScope(UUID adviserId, UUID branchId) {
        public boolean limited() {
            return adviserId != null || branchId != null;
        }

        public boolean useAdviser() { return adviserId != null; }

        public boolean useBranch() { return branchId != null; }

        /** The value to pass for a limit that is off: a placeholder that the query's flag makes it ignore. */
        public UUID adviserParam() { return adviserId != null ? adviserId : InsBrokRules.NO_BRANCH; }

        public UUID branchParam() { return branchId != null ? branchId : InsBrokRules.NO_BRANCH; }
    }

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public boolean scopeOn(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList(
                "SELECT adviser_scope_on FROM insbrok_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    @Transactional(readOnly = true)
    public boolean branchScopeOn(TenantId tenantId) {
        List<Boolean> rows = jdbc.queryForList(
                "SELECT branch_scope_on FROM insbrok_settings WHERE tenant_id = ?", Boolean.class, tenantId.getValue());
        return !rows.isEmpty() && rows.get(0);
    }

    /** The limits that apply to the signed-in person. Nothing is limited for admins, see-all holders or a job with no signed-in person. */
    @Transactional(readOnly = true)
    public ClientScope scope(TenantId tenantId) {
        UUID user = currentUser();
        if (user == null || seesEverything()) return new ClientScope(null, null);
        UUID adviser = scopeOn(tenantId) ? user : null;
        UUID branch = null;
        if (branchScopeOn(tenantId)) {
            List<UUID> mine = jdbc.queryForList("SELECT branch_label_id FROM insbrok_user_branches WHERE tenant_id = ? AND user_id = ?", UUID.class, tenantId.getValue(), user);
            branch = mine.isEmpty() ? InsBrokRules.NO_BRANCH : mine.get(0);
        }
        return new ClientScope(adviser, branch);
    }

    /**
     * Adds the limits on a lead table (the given alias) to a query, with their values appended to args in order. A lead belongs to its owner, so
     * adviser access means the lead's owner is the person, and branch access means the lead's owner is in the person's branch. A lead with no
     * owner is outside any limit. Returns text that starts and ends with a space, or an empty string when the person is not limited.
     */
    @Transactional(readOnly = true)
    public String leadScope(TenantId tenantId, String alias, List<Object> args) {
        ClientScope s = scope(tenantId);
        StringBuilder sql = new StringBuilder();
        if (s.adviserId() != null) { sql.append(" AND ").append(alias).append(".owner_user_id = ? "); args.add(s.adviserId()); }
        if (s.branchId() != null) {
            sql.append(" AND EXISTS (SELECT 1 FROM insbrok_user_branches ub WHERE ub.tenant_id = ").append(alias).append(".tenant_id AND ub.user_id = ")
                    .append(alias).append(".owner_user_id AND ub.branch_label_id = ?) ");
            args.add(s.branchId());
        }
        return sql.toString();
    }

    /** Throws "not found" when the person may not see a lead with this owner. */
    @Transactional(readOnly = true)
    public void requireLeadOwner(TenantId tenantId, UUID ownerUserId, UUID leadId) {
        ClientScope s = scope(tenantId);
        if (!s.limited()) return;
        UUID ownerBranch = null;
        if (s.useBranch() && ownerUserId != null) {
            List<UUID> b = jdbc.queryForList("SELECT branch_label_id FROM insbrok_user_branches WHERE tenant_id = ? AND user_id = ?", UUID.class, tenantId.getValue(), ownerUserId);
            ownerBranch = b.isEmpty() ? null : b.get(0);
        }
        if (!InsBrokRules.withinScope(s.adviserId(), s.branchId(), ownerUserId, ownerBranch)) throw new ResourceNotFoundException("InsBrokLead", String.valueOf(leadId));
    }

    /**
     * Adds the limits on a client table (the given alias) to a query, with their values appended to args in order. Returns text that starts
     * with a space and ends with one, or an empty string when the person is not limited.
     */
    @Transactional(readOnly = true)
    public String clientScope(TenantId tenantId, String alias, List<Object> args) {
        ClientScope s = scope(tenantId);
        StringBuilder sql = new StringBuilder();
        if (s.adviserId() != null) { sql.append(" AND ").append(alias).append(".adviser_user_id = ? "); args.add(s.adviserId()); }
        if (s.branchId() != null) { sql.append(" AND ").append(alias).append(".branch_label_id = ? "); args.add(s.branchId()); }
        return sql.toString();
    }

    /** Throws "not found" when the person may not see this client's records. */
    @Transactional(readOnly = true)
    public void requireClient(TenantId tenantId, UUID clientId) {
        ClientScope s = scope(tenantId);
        if (!s.limited()) return;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT adviser_user_id, branch_label_id FROM insbrok_clients WHERE tenant_id = ? AND id = ?", tenantId.getValue(), clientId);
        if (rows.isEmpty() || !InsBrokRules.withinScope(s.adviserId(), s.branchId(), (UUID) rows.get(0).get("adviser_user_id"), (UUID) rows.get(0).get("branch_label_id"))) {
            throw new ResourceNotFoundException("InsBrokClient", String.valueOf(clientId));
        }
    }

    /** Throws a refusal unless the signed-in person is an admin. */
    public static void requireAdmin(String what) {
        if (!isAdmin()) throw new org.springframework.security.access.AccessDeniedException(what);
    }

    /** Insurer statements and matching cover every client, so while adviser or branch access is on they are for admins and see-all holders only. */
    @Transactional(readOnly = true)
    public void requireUnrestricted(TenantId tenantId) {
        if (scope(tenantId).limited()) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Insurer statements are for admins while adviser or branch access is switched on.");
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
        return has("INSURANCEBROKERAGE_ADMIN");
    }

    /** Figures across every client are for admins and see-all holders only, whatever the adviser and branch switches are set to. */
    public static void requireSeesEverything(String what) {
        if (!seesEverything()) throw new org.springframework.security.access.AccessDeniedException(what);
    }

    /** Whether the signed-in person sees every client: an admin, or anyone holding INSURANCEBROKERAGE_VIEW_ALL. */
    public static boolean seesEverything() {
        return has("INSURANCEBROKERAGE_ADMIN") || has("INSURANCEBROKERAGE_VIEW_ALL");
    }

    private static boolean has(String authority) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
