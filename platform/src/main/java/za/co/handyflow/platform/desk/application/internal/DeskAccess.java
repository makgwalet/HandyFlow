package za.co.handyflow.platform.desk.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility.Facts;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility.Viewer;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * The one place that decides whether the signed-in person may open a given ticket (rules: DeskVisibility). Every staff
 * route that takes a ticket id goes through requireVisible, so a ticket that cannot be seen looks exactly like one that
 * does not exist (404, never 403).
 * <p>
 * When there is no signed-in person at all (the hourly sweeps, and unit tests) the check is skipped. Every staff controller
 * method needs a signed-in user before it runs, so that case cannot be reached from outside.
 */
public final class DeskAccess {

    public static final String VIEW_ALL = "DESK_VIEW_ALL";
    public static final String CONFIDENTIAL = "DESK_CONFIDENTIAL";

    private DeskAccess() {}

    /** The signed-in person and what they may widen, or null when nobody is signed in. */
    public static Viewer viewer() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !a.isAuthenticated()) return null;
        boolean all = false, conf = false;
        for (GrantedAuthority g : a.getAuthorities()) {
            if (VIEW_ALL.equals(g.getAuthority())) all = true;
            else if (CONFIDENTIAL.equals(g.getAuthority())) conf = true;
        }
        UUID user = null;
        try { user = TenantContext.getCurrentUserId(); } catch (RuntimeException ignored) { /* support session: no user identity */ }
        return new Viewer(user, all, conf);
    }

    /** The viewer used by list queries: nobody signed in sees everything (system use only). */
    public static Viewer viewerOrSystem() {
        Viewer v = viewer();
        return v != null ? v : new Viewer(null, true, true);
    }

    public static Facts factsOf(JdbcTemplate jdbc, Viewer v, DeskTicket t) {
        boolean team = false, listed = false;
        if (v.userId() != null) {
            if (t.getTeamId() != null && !t.isRestricted()) {
                Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_team_members WHERE team_id = ? AND user_id = ?",
                        Integer.class, t.getTeamId(), v.userId());
                team = n != null && n > 0;
            }
            if (t.isRestricted()) {
                Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM desk_ticket_access WHERE ticket_id = ? AND user_id = ?",
                        Integer.class, t.getId(), v.userId());
                listed = n != null && n > 0;
            }
        }
        return new Facts(t.isRestricted(), t.getCreatedBy(), t.getAssignedTo(), t.getApproverId(), team, listed);
    }

    public static boolean canSee(JdbcTemplate jdbc, DeskTicket t) {
        Viewer v = viewer();
        return v == null || DeskVisibility.canSee(v, factsOf(jdbc, v, t));
    }

    /** Throws "ticket not found" when the signed-in person may not see this ticket. */
    public static void requireVisible(JdbcTemplate jdbc, TenantId tenantId, DeskTicket t) {
        if (!canSee(jdbc, t)) throw new ResourceNotFoundException("Ticket", t.getId().toString());
    }

    /** Records that a confidential ticket was opened or used. Write access is needed, so not for read-only transactions. */
    public static void logConfidential(JdbcTemplate jdbc, TenantId tenantId, DeskTicket t, String action) {
        if (!t.isRestricted()) return;
        Viewer v = viewer();
        jdbc.update("INSERT INTO desk_confidential_access_log (tenant_id, ticket_id, user_id, action) VALUES (?, ?, ?, ?)",
                tenantId.getValue(), t.getId(), v == null ? null : v.userId(), action);
    }
}
