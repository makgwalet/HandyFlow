package za.co.handyflow.platform.contracting.domain.model;

import java.util.Collection;
import java.util.UUID;

/** Who may open a confidential contract. An ordinary contract is open to everyone who holds a contracts permission. */
public final class ConfidentialityRules {
    private ConfidentialityRules() {}

    public static boolean canOpen(boolean confidential, UUID creator, UUID user, Collection<UUID> named, boolean holdsOverride) {
        if (!confidential) return true;
        if (user == null) return false;
        return holdsOverride || user.equals(creator) || (named != null && named.contains(user));
    }

    /** Who may change a contract's confidentiality: its creator, or someone holding the override. */
    public static boolean canChange(UUID creator, UUID user, boolean holdsOverride) {
        return user != null && (holdsOverride || user.equals(creator));
    }
}
