package za.co.handyflow.platform.collectionsagency.application.internal;

import java.util.Set;

/** Pure rules for disputes on a debtor account. */
public final class CollAgencyDisputeRules {

    private CollAgencyDisputeRules() {}

    private static final Set<String> TERMINAL = Set.of("RECOVERED", "RETURNED_TO_CLIENT", "WRITTEN_OFF", "CLOSED");
    private static final Set<String> VIA = Set.of("DEBTOR", "CLIENT", "OTHER");
    private static final Set<String> OUTCOMES = Set.of("DEBT_STANDS", "RETURNED_TO_CLIENT");

    /** Why a dispute cannot be raised, or null. */
    public static String raiseProblem(String accountStatus, boolean alreadyOpen, String raisedVia, String reason) {
        if (TERMINAL.contains(accountStatus)) return "This account is " + accountStatus.replace('_', ' ').toLowerCase() + ", so it cannot be disputed.";
        if (alreadyOpen) return "This account already has an open dispute. Resolve it first.";
        if (raisedVia == null || !VIA.contains(raisedVia)) return "Say who raised the dispute: the debtor, the client or someone else.";
        if (reason == null || reason.isBlank()) return "Write down what is disputed.";
        return null;
    }

    /** Why a dispute cannot be resolved, or null. */
    public static String resolveProblem(boolean isOpen, String outcome, String note) {
        if (!isOpen) return "This dispute is already resolved.";
        if (outcome == null || !OUTCOMES.contains(outcome)) return "Choose how it ended: the debt stands, or the account is returned to the client.";
        if (note == null || note.isBlank()) return "Write down why it ended this way.";
        return null;
    }

    /** The status the account goes back to when a dispute ends with the debt standing. */
    public static String statusAfterDebtStands(String previousStatus) {
        if (previousStatus == null || "DISPUTED".equals(previousStatus) || TERMINAL.contains(previousStatus) || "PLACED".equals(previousStatus)) return "IN_PROGRESS";
        return previousStatus;
    }

    /** Why a payment plan cannot be proposed because of a dispute, or null. Only judged when the hold is switched on. */
    public static String planProblem(boolean holdEnforced, boolean hasOpenDispute) {
        if (holdEnforced && hasOpenDispute) return "This account is under dispute. A payment plan cannot be agreed until the dispute is resolved.";
        return null;
    }
}
