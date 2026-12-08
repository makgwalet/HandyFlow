package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.*;

/** Compares who a plan entry allocated days to with who is assigned to the engagement raised from it. Pure logic. */
public final class StaffingRules {
    private StaffingRules() {}

    public record Gap(List<UUID> plannedNotAssigned, List<UUID> assignedNotPlanned) {
        public boolean matches() { return plannedNotAssigned.isEmpty() && assignedNotPlanned.isEmpty(); }
    }

    /** Each list keeps the order of its source and has no repeats. A person in both is not a gap. */
    public static Gap compare(Collection<UUID> allocated, Collection<UUID> assigned) {
        Set<UUID> a = new LinkedHashSet<>(allocated), s = new LinkedHashSet<>(assigned);
        List<UUID> missing = new ArrayList<>(), extra = new ArrayList<>();
        for (UUID u : a) if (!s.contains(u)) missing.add(u);
        for (UUID u : s) if (!a.contains(u)) extra.add(u);
        return new Gap(missing, extra);
    }

    /** A plan with no allocations at all has nothing to compare, so assigned people are not flagged. */
    public static boolean comparable(Collection<UUID> allocated) { return allocated != null && !allocated.isEmpty(); }
}
