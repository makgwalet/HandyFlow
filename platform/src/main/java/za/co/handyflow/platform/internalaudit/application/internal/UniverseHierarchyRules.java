package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Rules for the audit universe tree: entity types, parent choice and review dates. Pure logic, no database. */
public final class UniverseHierarchyRules {
    private UniverseHierarchyRules() {}

    public static final List<String> TYPES = List.of("ORGANISATION", "LEGAL_ENTITY", "DEPARTMENT", "BRANCH", "PROCESS", "SYSTEM", "PROJECT", "THIRD_PARTY", "OTHER");
    public static final int MAX_DEPTH = 8, MIN_MONTHS = 1, MAX_MONTHS = 120;

    public static String typeProblem(String type) {
        return type == null || TYPES.contains(type) ? null : "Unknown type: " + type + ".";
    }

    public static String frequencyProblem(Integer months) {
        if (months == null) return null;
        return months < MIN_MONTHS || months > MAX_MONTHS ? "Audit frequency must be " + MIN_MONTHS + " to " + MAX_MONTHS + " months." : null;
    }

    /**
     * Why this parent cannot be chosen, or null. Walks up from the proposed parent using parentOf (entry id to its parent id, or null at the top).
     * selfId is null for a new entry. Refuses the entry itself, any of its own descendants (a loop), and a tree deeper than MAX_DEPTH.
     */
    public static String parentProblem(UUID selfId, UUID parentId, Function<UUID, UUID> parentOf) {
        if (parentId == null) return null;
        if (parentId.equals(selfId)) return "An area cannot be its own parent.";
        int depth = 1;
        UUID at = parentId;
        while (at != null) {
            if (at.equals(selfId)) return "That would make the area a parent of itself through its own sub-areas.";
            at = parentOf.apply(at);
            if (at != null && ++depth > MAX_DEPTH) return "The universe can be at most " + MAX_DEPTH + " levels deep.";
        }
        return null;
    }

    /** When the area is next due for audit: the last audit plus the set frequency. Null when either is not known. */
    public static LocalDate nextReview(LocalDate lastAudit, Integer months) {
        return lastAudit == null || months == null ? null : lastAudit.plusMonths(months);
    }
}
