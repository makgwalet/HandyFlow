package za.co.handyflow.platform.debtcollection.application.internal;

import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.util.EnumSet;
import java.util.Set;

/**
 * Which status a person may move a case to by hand when controlled transitions are switched on. Dispute, handover,
 * write-off and close each have their own action, so a manual move cannot go into or out of the states they own.
 * Settled needs nothing outstanding. Pure: no database, no clock.
 */
public final class CaseTransitionRules {

    private CaseTransitionRules() {}

    private static final Set<CaseStatus> WORKING = EnumSet.of(CaseStatus.OPEN, CaseStatus.DEMAND_SENT, CaseStatus.PAYMENT_PLAN_ACTIVE);

    /** Statuses a person may choose from {@code from}. */
    public static Set<CaseStatus> allowedTargets(CaseStatus from, boolean nothingOutstanding) {
        Set<CaseStatus> out = EnumSet.noneOf(CaseStatus.class);
        if (WORKING.contains(from)) {
            out.addAll(WORKING);
            out.remove(from);
            if (nothingOutstanding) out.add(CaseStatus.SETTLED);
        } else if (from == CaseStatus.SETTLED) {
            out.add(CaseStatus.OPEN);
        }
        return out;
    }

    /** Null when the move is allowed; otherwise a sentence saying why not and what to do instead. */
    public static String problem(CaseStatus from, CaseStatus to, boolean nothingOutstanding) {
        if (from == to) return "The case is already " + to + ".";
        if (allowedTargets(from, nothingOutstanding).contains(to)) return null;
        switch (to) {
            case DISPUTED: return "A case goes into dispute when a dispute is opened on it.";
            case HANDED_TO_LEGAL: return "Start a legal handover instead.";
            case WRITTEN_OFF: return "Use Write off instead.";
            case CLOSED: return "Use Close case instead.";
            case SETTLED:
                if (WORKING.contains(from)) return "A case can only be settled when nothing is outstanding.";
                break;
            default: break;
        }
        switch (from) {
            case DISPUTED: return "Resolve the dispute first; the case then returns to its earlier status.";
            case HANDED_TO_LEGAL: return "The case is with the lawyer. Its status follows the handover.";
            case WRITTEN_OFF: case CLOSED: return "This case is finished and cannot be moved.";
            default: return "This move is not allowed from " + from + ".";
        }
    }
}
