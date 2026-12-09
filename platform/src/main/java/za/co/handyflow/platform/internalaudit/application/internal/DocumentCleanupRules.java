package za.co.handyflow.platform.internalaudit.application.internal;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * When the old database copy of a workpaper file may be released. Pure rules, no database. The conditions are the ones in the 8 December decision:
 * every file verified-and-cut-over or deliberately excluded, retrieval tested, backups verified, owner approval, and the rollback period over.
 * The periods are proposed defaults, not confirmed: 30 days of rollback, and a confirmation counts for 14 days.
 */
public final class DocumentCleanupRules {
    private DocumentCleanupRules() {}

    public static final int ROLLBACK_DAYS = 30, CONFIRMATION_VALID_DAYS = 14;
    public static final String RETRIEVAL = "RETRIEVAL_TESTED", BACKUPS = "BACKUPS_VERIFIED", APPROVAL = "OWNER_APPROVAL";
    public static final List<String> GATES = List.of(RETRIEVAL, BACKUPS, APPROVAL);

    public record Gate(Instant at, UUID by) {}

    /** What stops a release right now, in plain words. Empty means every condition is met. {@code runner} is who is asking to release. */
    public static List<String> blockers(int unresolved, int undiscovered, int fallbacksLast7Days, Map<String, Gate> gates, Instant now, UUID runner) {
        List<String> out = new ArrayList<>();
        if (unresolved > 0) out.add(unresolved + " file(s) are not yet moved and checked: each must be cut over or deliberately excluded.");
        if (undiscovered > 0) out.add(undiscovered + " stored file(s) have not been looked at by the move yet.");
        if (fallbacksLast7Days > 0) out.add("Documents could not give back the right bytes " + fallbacksLast7Days + " time(s) in the last 7 days; find out why first.");
        for (String g : GATES) {
            Gate gate = gates.get(g);
            if (gate == null) out.add(label(g) + " has not been confirmed.");
            else if (stale(gate.at(), now)) out.add(label(g) + " was confirmed more than " + CONFIRMATION_VALID_DAYS + " days ago; confirm it again.");
        }
        Gate approval = gates.get(APPROVAL);
        if (approval != null && runner != null && runner.equals(approval.by())) out.add("The owner approval must come from someone other than the person releasing.");
        return out;
    }

    /** A file may only be released once it has been on Documents for the whole rollback period. */
    public static boolean pastRollbackPeriod(Instant cutoverAt, Instant now) {
        return cutoverAt != null && !cutoverAt.plus(Duration.ofDays(ROLLBACK_DAYS)).isAfter(now);
    }

    static boolean stale(Instant at, Instant now) { return at == null || at.plus(Duration.ofDays(CONFIRMATION_VALID_DAYS)).isBefore(now); }

    public static String label(String gate) {
        return switch (gate) {
            case RETRIEVAL -> "The retrieval test";
            case BACKUPS -> "The backup check";
            case APPROVAL -> "The owner approval";
            default -> gate;
        };
    }
}
