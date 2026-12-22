package za.co.handyflow.platform.hr.application.internal;

import java.util.Set;
import java.util.UUID;

/**
 * Who may use "My pay" and "My leave", and what they may do there. These screens always show the signed-in person's own record: the person
 * is found from the login, never from an id in the address. Someone whose employment has ended gets no access; HR sends them copies.
 */
public final class SelfServiceRules {

    private SelfServiceRules() {}

    /** Active and suspended employees use self-service. A leaver does not. */
    public static boolean mayUse(String employeeStatus) {
        return "ACTIVE".equals(employeeStatus) || "SUSPENDED".equals(employeeStatus);
    }

    /** A payslip is shown only once its run is issued, and only to the person it belongs to. Staff rights do not widen "My pay". */
    public static boolean mayReadOwnPayslip(boolean own, boolean runIssued) {
        return own && runIssued;
    }

    /** Employees cancel their own request only while it is still waiting for approval. Approved leave goes through a manager or HR. */
    public static String cancelProblem(boolean own, String requestStatus) {
        if (!own) return "You can only cancel your own leave request.";
        if (!"PENDING".equals(requestStatus)) return "Only a request that is still waiting can be cancelled here. Ask your manager or HR about leave that is already decided.";
        return null;
    }

    /** The requests an employee sees: only those of their own record. */
    public static Set<UUID> ownOnly(UUID employeeId) {
        return Set.of(employeeId);
    }
}
