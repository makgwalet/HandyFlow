package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure rules for a client's engagement lifecycle. Tested without Spring. */
public final class ClientLifecycleRules {
    private ClientLifecycleRules() {}

    public static final String ONBOARDING = "ONBOARDING", ACTIVE = "ACTIVE", PAUSED = "PAUSED", OFFBOARDING = "OFFBOARDING", CLOSED = "CLOSED";
    public static final int MIN_REASON = 10;

    private static final Map<String, Set<String>> NEXT = Map.of(
            ONBOARDING, Set.of(ACTIVE, CLOSED),
            ACTIVE, Set.of(PAUSED, OFFBOARDING),
            PAUSED, Set.of(ACTIVE, OFFBOARDING),
            OFFBOARDING, Set.of(CLOSED, ACTIVE),
            CLOSED, Set.of(ACTIVE));

    /** What a client is now: its recorded stage, else ACTIVE, or CLOSED if it was deactivated before stages existed. */
    public static String current(String recordedStage, boolean clientActive) {
        return recordedStage != null ? recordedStage : clientActive ? ACTIVE : CLOSED;
    }

    /** Where it may go next. A client with no recorded stage may also be put into onboarding. */
    public static Set<String> nextStages(String current, boolean hasRecordedStage) {
        Set<String> n = new java.util.TreeSet<>(NEXT.getOrDefault(current, Set.of()));
        if (!hasRecordedStage && ACTIVE.equals(current)) n.add(ONBOARDING);
        return n;
    }

    public record Facts(boolean ficaCompleted, boolean letterAccepted, int unbilledEntries, BigDecimal unbilledValue, int unpaidFeeNotes,
                        BigDecimal unpaidBalance, int openDeadlines, int openDocumentRequests) {}

    /** What is not ready for the move. Empty means the move may go ahead without an override. */
    public static List<String> blockers(String from, String to, Facts f) {
        List<String> b = new ArrayList<>();
        if (ACTIVE.equals(to) && ONBOARDING.equals(from)) {
            if (!f.ficaCompleted()) b.add("FICA is not complete.");
            if (!f.letterAccepted()) b.add("There is no accepted engagement letter.");
        }
        if (CLOSED.equals(to) && !ONBOARDING.equals(from)) {
            if (f.unbilledEntries() > 0) b.add(f.unbilledEntries() + " unbilled time entr" + (f.unbilledEntries() == 1 ? "y" : "ies") + " (" + f.unbilledValue() + ") not yet billed.");
            if (f.unpaidFeeNotes() > 0) b.add(f.unpaidFeeNotes() + " fee note" + (f.unpaidFeeNotes() == 1 ? "" : "s") + " not fully paid (" + f.unpaidBalance() + " outstanding).");
            if (f.openDeadlines() > 0) b.add(f.openDeadlines() + " tax deadline" + (f.openDeadlines() == 1 ? "" : "s") + " still open.");
            if (f.openDocumentRequests() > 0) b.add(f.openDocumentRequests() + " document request" + (f.openDocumentRequests() == 1 ? "" : "s") + " still open.");
        }
        return b;
    }

    /** Null when the request is acceptable, otherwise why not. Overriding needs a partner and a reason. */
    public static String moveProblem(String from, boolean hasRecordedStage, String to, String reason, List<String> blockers, boolean override, boolean canOverride) {
        if (to == null || !Set.of(ONBOARDING, ACTIVE, PAUSED, OFFBOARDING, CLOSED).contains(to)) return "Choose a stage.";
        if (!nextStages(from, hasRecordedStage).contains(to)) return "A client that is " + from.toLowerCase() + " cannot move to " + to.toLowerCase() + " from here.";
        if (reasonRequired(from, to, hasRecordedStage) && (reason == null || reason.trim().length() < MIN_REASON))
            return "Give a reason of at least " + MIN_REASON + " characters.";
        if (!blockers.isEmpty()) {
            if (!override) return "Not ready: " + String.join(" ", blockers);
            if (!canOverride) return "Not ready: " + String.join(" ", blockers) + " Only a partner can move the client anyway.";
            if (reason == null || reason.trim().length() < MIN_REASON) return "Give a reason of at least " + MIN_REASON + " characters for moving the client anyway.";
        }
        return null;
    }

    /** The routine start of onboarding and the finish of a clean onboarding need no reason; everything else does. */
    public static boolean reasonRequired(String from, String to, boolean hasRecordedStage) {
        if (ONBOARDING.equals(to) && !hasRecordedStage) return false;
        return !(ONBOARDING.equals(from) && ACTIVE.equals(to));
    }

    /** Closing a client deactivates it; bringing it back reactivates it. Null means leave the client's active flag alone. */
    public static Boolean activeAfter(String to) {
        return CLOSED.equals(to) ? Boolean.FALSE : ACTIVE.equals(to) ? Boolean.TRUE : null;
    }
}
