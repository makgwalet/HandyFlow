package za.co.handyflow.platform.contracting.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Who in the tenant is told about a contract's events (a decline, an amendment request, the executed copy): the person who created the
 * contract; if that person cannot be reached (left, inactive, no email), the tenant's administrators. Never an address outside the tenant.
 */
public final class ContractNoticeRules {
    private ContractNoticeRules() {}

    public static List<za.co.handyflow.platform.notifications.application.Recipient> pick(
            List<za.co.handyflow.platform.notifications.application.Recipient> creator,
            Supplier<List<za.co.handyflow.platform.notifications.application.Recipient>> admins) {
        List<za.co.handyflow.platform.notifications.application.Recipient> first = usable(creator);
        return first.isEmpty() ? usable(admins.get()) : first;
    }

    private static List<za.co.handyflow.platform.notifications.application.Recipient> usable(
            List<za.co.handyflow.platform.notifications.application.Recipient> in) {
        List<za.co.handyflow.platform.notifications.application.Recipient> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (in == null) return out;
        for (var r : in) {
            if (r == null || r.email() == null || r.email().isBlank()) continue;
            if (seen.add(r.email().trim().toLowerCase())) out.add(r);
        }
        return out;
    }
}
