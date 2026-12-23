package za.co.handyflow.platform.hr.domain.model;

import za.co.handyflow.platform.hr.dto.LeaveRequestResponse;

import java.time.LocalDate;
import java.util.Set;

/**
 * What a line manager (or anyone without full HR access) sees of a leave request (owner decision 0910, 23 Dec 2026). Dates, leave type, days,
 * status and the approver's rejection reason always show. The employee's own free-text reason and the medical certificate flags are hidden for
 * sick, family responsibility and maternity leave, and for any leave that is already finished, because those can hold medical or personal detail.
 * HR (HR_READ, HR_MANAGE or HR_SENSITIVE_READ) sees everything. Pure.
 */
public final class LeaveVisibilityRules {

    private LeaveVisibilityRules() {}

    /** Leave types whose free-text reason is never shown outside HR. */
    public static final Set<String> PRIVATE_TYPES = Set.of(LeaveRules.SICK, LeaveRules.FAMILY, LeaveRules.MATERNITY);

    public static boolean hidesDetail(String leaveType, String status, LocalDate endDate, LocalDate today) {
        if (leaveType != null && PRIVATE_TYPES.contains(leaveType)) return true;
        return "APPROVED".equals(status) && endDate != null && endDate.isBefore(today);
    }

    /** The same request without the employee's reason and the certificate flags when the viewer may not see them. */
    public static LeaveRequestResponse forViewer(LeaveRequestResponse r, boolean fullDetail, LocalDate today) {
        if (fullDetail || !hidesDetail(r.leaveType(), r.status(), r.endDate(), today)) return r;
        return new LeaveRequestResponse(r.id(), r.employeeId(), r.employeeName(), r.leaveType(), r.startDate(), r.endDate(), r.daysRequested(),
                null, r.status(), r.rejectionReason(), r.createdAt(), r.halfDay(), false, false);
    }
}
