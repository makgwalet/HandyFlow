package za.co.handyflow.platform.desk.domain.model;

import java.util.Set;
import java.util.UUID;

/**
 * Who may see a ticket. Pure rules, no I/O. The INTERNAL channel gives nobody any access by itself.
 * <ul>
 *   <li>Ordinary ticket: people with the "see all tickets" permission (managers), plus the person who created it, the
 *       assigned agent, the named approver, and members of the team it is assigned to.</li>
 *   <li>Confidential ticket (HR, payroll, legal, other): only the creator, the assigned agent, the named approver, people
 *       on the ticket's access list, and holders of the "confidential tickets" permission. The see-all permission does
 *       not open it.</li>
 * </ul>
 * The same rules are written as a query in DeskTicketRepository.findVisible; keep the two in step.
 */
public final class DeskVisibility {

    public static final Set<String> CATEGORIES = Set.of("HR", "PAYROLL", "LEGAL", "OTHER");

    /** The person asking: their id and the two permissions that widen what they see. */
    public record Viewer(UUID userId, boolean viewAll, boolean confidential) {}

    /** The facts about a ticket that decide visibility. */
    public record Facts(boolean restricted, UUID createdBy, UUID assignedTo, UUID approverId,
                        boolean inTicketTeam, boolean onAccessList) {}

    private DeskVisibility() {}

    public static boolean canSee(Viewer v, Facts f) {
        if (v == null || f == null) return false;
        boolean involved = v.userId() != null
                && (v.userId().equals(f.createdBy()) || v.userId().equals(f.assignedTo()) || v.userId().equals(f.approverId()));
        if (f.restricted()) return v.confidential() || involved || f.onAccessList();
        return v.viewAll() || involved || f.inTicketTeam();
    }

    /** Who may mark a ticket confidential, lift that, or change its access list: those involved, and confidential-permission holders. */
    public static boolean mayChangeRestriction(Viewer v, Facts f) {
        if (!canSee(v, f)) return false;
        return v.confidential() || (v.userId() != null
                && (v.userId().equals(f.createdBy()) || v.userId().equals(f.assignedTo())));
    }

    /** The category in upper case, or null when it is not one of HR, PAYROLL, LEGAL, OTHER. */
    public static String cleanCategory(String raw) {
        if (raw == null) return null;
        String c = raw.strip().toUpperCase(java.util.Locale.ROOT);
        return CATEGORIES.contains(c) ? c : null;
    }

    public static String categoryProblem(String raw) {
        return cleanCategory(raw) == null ? "A confidential ticket needs a category: HR, PAYROLL, LEGAL or OTHER." : null;
    }

    public static final int MAX_ACCESS_LIST = 25;

    /** Message when the access list is too long, otherwise null. */
    public static String accessListProblem(int size) {
        return size > MAX_ACCESS_LIST ? "A confidential ticket can name at most " + MAX_ACCESS_LIST + " people." : null;
    }
}
