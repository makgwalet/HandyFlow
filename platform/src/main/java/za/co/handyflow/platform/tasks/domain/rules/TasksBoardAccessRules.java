package za.co.handyflow.platform.tasks.domain.rules;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Who can see a board. COMPANY boards are open to everyone who can use Tasks (what every board was before). MEMBERS boards are seen only by
 * their listed members, and by TASKS_ADMIN holders, whose access is recorded. Nothing here touches the database.
 */
public final class TasksBoardAccessRules {

    public static final String COMPANY = "COMPANY";
    public static final String MEMBERS = "MEMBERS";
    public static final String ADMIN_OPENED = "ADMIN_OPENED";
    public static final String ACCESS_CHANGED = "ACCESS_CHANGED";

    private TasksBoardAccessRules() {}

    /** Only the two known values; null means COMPANY. Anything else is refused. */
    public static String requireVisibility(String value) {
        if (value == null) return COMPANY;
        String v = value.strip().toUpperCase();
        if (COMPANY.equals(v) || MEMBERS.equals(v)) return v;
        throw new IllegalArgumentException("Visibility must be COMPANY or MEMBERS");
    }

    public static boolean isMembersOnly(String visibility) { return MEMBERS.equals(visibility); }

    public static boolean mayOpen(String visibility, boolean isMember, boolean isAdmin) {
        return !isMembersOnly(visibility) || isMember || isAdmin;
    }

    /** True when an administrator is only getting in as an administrator, which is what gets recorded. */
    public static boolean isAdminOnlyAccess(String visibility, boolean isMember, boolean isAdmin) {
        return isMembersOnly(visibility) && !isMember && isAdmin;
    }

    /** A members-only board needs at least one member, or nobody but administrators could ever open it. */
    public static List<UUID> requireMembers(String visibility, List<UUID> memberIds) {
        Set<UUID> distinct = new LinkedHashSet<>();
        if (memberIds != null) for (UUID id : memberIds) if (id != null) distinct.add(id);
        if (isMembersOnly(visibility) && distinct.isEmpty()) {
            throw new IllegalArgumentException("A members-only board needs at least one member");
        }
        return List.copyOf(distinct);
    }

    /** The people to add and the people to remove to get from the current members to the wanted ones. */
    public record Change(List<UUID> add, List<UUID> remove) {
        public boolean isEmpty() { return add.isEmpty() && remove.isEmpty(); }
    }

    public static Change change(Set<UUID> current, List<UUID> wanted) {
        List<UUID> add = wanted.stream().filter(id -> !current.contains(id)).toList();
        List<UUID> remove = current.stream().filter(id -> !wanted.contains(id)).sorted().toList();
        return new Change(add, remove);
    }

    public static String describeChange(String oldVisibility, String newVisibility, int added, int removed) {
        StringBuilder sb = new StringBuilder();
        if (!oldVisibility.equals(newVisibility)) sb.append("visibility ").append(oldVisibility).append(" to ").append(newVisibility).append("; ");
        if (added > 0) sb.append(added).append(added == 1 ? " member added; " : " members added; ");
        if (removed > 0) sb.append(removed).append(removed == 1 ? " member removed; " : " members removed; ");
        return sb.length() == 0 ? "no change" : sb.substring(0, sb.length() - 2);
    }
}
