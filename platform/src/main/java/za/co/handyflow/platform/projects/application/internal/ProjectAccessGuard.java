package za.co.handyflow.platform.projects.application.internal;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.projects.domain.model.ProjectMember;
import za.co.handyflow.platform.projects.domain.repository.ProjectMemberRepository;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Decides what the current user can do on a project.
 *
 * MODES (per tenant, table project_settings; a tenant with no row yet is restricted):
 *  - false: everyone with the right tenant-wide authority has FULL access, exactly
 *    as before this chunk. Membership rows are still recorded.
 *  - true:  access needs a membership row (role → capabilities), except that users
 *    holding PM_ADMIN bypass (so a tenant can never lock itself out).
 *
 * Fail-safe: in restricted mode, no resolvable user → NONE.
 */
@Component
public class ProjectAccessGuard {

    public static final String ADMIN_AUTHORITY = "PM_ADMIN";
    public static final String COST_AUTHORITY  = "PM_COST_READ";

    private final ProjectMemberRepository memberRepo;
    /** Fixed answer for every tenant (tests only). Null in the running app, where each tenant's own setting is used. */
    private final Boolean fixed;
    private final ProjectRestrictionLookup lookup;

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectAccessGuard(ProjectMemberRepository memberRepo, ProjectRestrictionLookup lookup) {
        this.memberRepo = memberRepo;
        this.lookup = lookup;
        this.fixed = null;
    }

    /** One answer for all tenants: for tests. */
    public ProjectAccessGuard(ProjectMemberRepository memberRepo, boolean restricted) {
        this.memberRepo = memberRepo;
        this.lookup = null;
        this.fixed = restricted;
    }

    /** Whether the current tenant's projects are limited to their members. No tenant in context means restricted. */
    public boolean isRestricted() {
        String t = TenantContext.getTenantId();
        if (t == null) return fixed != null ? fixed : true;
        try { return restricted(UUID.fromString(t)); } catch (IllegalArgumentException e) { return true; }
    }

    private boolean restricted(UUID tenantId) {
        return fixed != null ? fixed : lookup.restricted(tenantId);
    }

    /** True when the current authenticated user holds PM_ADMIN. */
    public boolean isAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> ADMIN_AUTHORITY.equals(a.getAuthority()));
    }

    /**
     * May the current user see money (budgets, costs, rates, margins) at all? Needs PM_COST_READ or PM_ADMIN. With no signed-in
     * user at all (a scheduler or an internal call) there is nobody to hide it from, so it is allowed, as before.
     */
    public boolean mayViewCost() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) return true;
        return auth.getAuthorities().stream()
                .anyMatch(a -> COST_AUTHORITY.equals(a.getAuthority()) || ADMIN_AUTHORITY.equals(a.getAuthority()));
    }

    // ── Single project ────────────────────────────────────────────────────────

    /** Access for the CURRENT user (from TenantContext / SecurityContext). */
    public ProjectAccess accessFor(UUID tenantId, UUID projectId) {
        if (!restricted(tenantId)) return ProjectAccess.FULL.costOnlyIf(mayViewCost());
        UUID userId = currentUserIdOrNull();
        if (userId == null) return ProjectAccess.NONE;
        return accessFor(tenantId, userId, projectId, isAdmin());
    }

    /** Explicit-user variant (used by the interceptor and by tests). */
    public ProjectAccess accessFor(UUID tenantId, UUID userId, UUID projectId, boolean admin) {
        if (admin) return ProjectAccess.FULL;
        if (!restricted(tenantId)) return ProjectAccess.FULL.costOnlyIf(mayViewCost());
        return memberRepo.findByProjectAndUser(tenantId, projectId, userId)
                .map(m -> ProjectAccess.of(m.getRole()).costOnlyIf(mayViewCost()))
                .orElse(ProjectAccess.NONE);
    }

    // ── Many projects (list pages) — one query, not N ─────────────────────────

    public Map<UUID, ProjectAccess> accessFor(UUID tenantId, Collection<UUID> projectIds) {
        Map<UUID, ProjectAccess> result = new HashMap<>();
        UUID userId = currentUserIdOrNull();
        boolean full = !restricted(tenantId) || isAdmin();
        if (full || projectIds.isEmpty()) {
            ProjectAccess all = isAdmin() ? ProjectAccess.FULL : ProjectAccess.FULL.costOnlyIf(mayViewCost());
            projectIds.forEach(id -> result.put(id, full ? all : ProjectAccess.NONE));
            return result;
        }
        projectIds.forEach(id -> result.put(id, ProjectAccess.NONE));
        if (userId != null) {
            for (ProjectMember m : memberRepo.findByUserAndProjects(tenantId, userId, projectIds)) {
                result.put(m.getProjectId(), ProjectAccess.of(m.getRole()).costOnlyIf(mayViewCost()));
            }
        }
        return result;
    }

    // ── Enforcement helpers ───────────────────────────────────────────────────

    public void requireView(UUID tenantId, UUID projectId) {
        if (!accessFor(tenantId, projectId).view()) throw hidden();
    }

    public void requireManageMembers(UUID tenantId, UUID projectId) {
        ProjectAccess a = accessFor(tenantId, projectId);
        if (!a.view()) throw hidden();
        if (!a.manageMembers()) throw forbidden("Only a project manager can change project members");
    }

    // ── Scoping for tenant-wide queries ───────────────────────────────────────

    /**
     * Returns the user id to scope list/dashboard queries to, or null when no
     * scoping applies (unrestricted mode, or PM_ADMIN). In restricted mode with
     * no resolvable user this throws rather than silently returning everything.
     */
    public UUID memberScopeUserId() {
        if (!isRestricted() || isAdmin()) return null;
        UUID userId = currentUserIdOrNull();
        if (userId == null) throw forbidden("Access denied");
        return userId;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static UUID currentUserIdOrNull() {
        String id = TenantContext.getUserId();
        if (id == null) return null;
        try { return UUID.fromString(id); } catch (IllegalArgumentException e) { return null; }
    }

    /** Non-members get the same 404 as a project that doesn't exist — existence isn't revealed. */
    public static HandyFlowException hidden() {
        return new HandyFlowException("Project not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
    }

    public static HandyFlowException forbidden(String message) {
        return new HandyFlowException(message, HttpStatus.FORBIDDEN, "FORBIDDEN");
    }
}