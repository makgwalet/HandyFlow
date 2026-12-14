package za.co.handyflow.platform.projects.application.internal;

import za.co.handyflow.platform.projects.domain.enums.ProjectMemberRole;

/** What the current user may do on one project. */
public record ProjectAccess(boolean view, boolean write, boolean cost, boolean manageMembers) {

    public static final ProjectAccess FULL = new ProjectAccess(true, true, true, true);
    public static final ProjectAccess NONE = new ProjectAccess(false, false, false, false);

    /** The same access, but cost is hidden unless {@code allowed} (the person's tenant-wide PM_COST_READ). */
    public ProjectAccess costOnlyIf(boolean allowed) {
        return cost && !allowed ? new ProjectAccess(view, write, false, manageMembers) : this;
    }

    public static ProjectAccess of(ProjectMemberRole role) {
        return new ProjectAccess(true, role.canWrite(), role.canViewCost(), role.canManageMembers());
    }
}