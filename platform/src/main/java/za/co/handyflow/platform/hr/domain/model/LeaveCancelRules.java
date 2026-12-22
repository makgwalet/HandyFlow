package za.co.handyflow.platform.hr.domain.model;

import java.time.LocalDate;

/**
 * Who may cancel a leave request. The employee, an approver and someone who may adjust balances keep what they could always do. The employee's line
 * manager (the person the employee reports to) may also cancel the request of someone who reports to them, and may cancel approved leave that has
 * started but not finished, with a reason. Leave that has finished can still only be cancelled by someone who may adjust balances. Pure.
 */
public final class LeaveCancelRules {

    private LeaveCancelRules() {}

    /** Why this person may not cancel, or null when they may. Only waiting and approved requests come here. */
    public static String problem(String status, LocalDate start, LocalDate end, LocalDate today, boolean owner, boolean approver, boolean adjuster, boolean manager) {
        if ("PENDING".equals(status)) {
            return owner || approver || manager ? null : "Only the employee, an approver or the employee's line manager can cancel this request.";
        }
        if (start.isAfter(today)) {
            return owner || approver || adjuster || manager ? null : "Only the employee, an approver or the employee's line manager can cancel this leave.";
        }
        boolean running = !end.isBefore(today);
        return adjuster || (manager && running) ? null
                : "Leave that has already started can only be cancelled by someone who may adjust balances, or by the employee's line manager while it is still running.";
    }

    /** Leave that has already started needs a reason. */
    public static boolean reasonRequired(LocalDate start, LocalDate today) { return !start.isAfter(today); }

    /** What the employee is told when their line manager cancels. Never repeats more than the dates, the type, the manager's name and the reason given. */
    public static String notice(String leaveType, LocalDate start, LocalDate end, String managerName, String reason) {
        String base = "Your " + leaveType.toLowerCase() + " leave (" + start + " to " + end + ") was cancelled by your line manager" + (managerName == null || managerName.isBlank() ? "" : ", " + managerName.trim());
        return reason == null || reason.isBlank() ? base + "." : base + ". Reason: " + reason.trim();
    }
}
