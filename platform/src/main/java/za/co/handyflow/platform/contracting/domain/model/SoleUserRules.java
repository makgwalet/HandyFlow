package za.co.handyflow.platform.contracting.domain.model;

import java.util.Collection;
import java.util.UUID;

/**
 * A sole-user exception lets the person who asked for something approve it themselves, for an organisation where nobody else could.
 * It is only fair when nobody else holds a role that can decide that approval.
 */
public final class SoleUserRules {
    private SoleUserRules() {}

    /** How many people other than the requester could decide it. */
    public static long otherApprovers(UUID requester, Collection<UUID> usersWhoCouldDecide) {
        if (usersWhoCouldDecide == null) return 0;
        return usersWhoCouldDecide.stream().filter(u -> u != null && !u.equals(requester)).distinct().count();
    }

    public static String refusal(long others) {
        return "Someone else can approve this (" + others + " other " + (others == 1 ? "person holds" : "people hold")
                + " a role that can), so a sole-user exception is not allowed. Ask them to approve it under Approvals.";
    }
}
