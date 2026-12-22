package za.co.handyflow.platform.hr.dto;

import java.util.UUID;

public final class SelfServiceDtos {

    private SelfServiceDtos() {}

    /** Who "My pay" and "My leave" are for. {@code linked} is false when the login is not linked to an employee record, or employment has ended. */
    public record Me(boolean linked, UUID employeeId, String fullName, String employeeNumber, String jobTitle, String reason) {
        public static Me notLinked(String reason) { return new Me(false, null, null, null, null, reason); }
    }

    public record LeaveRequestBody(String leaveType, java.time.LocalDate startDate, java.time.LocalDate endDate, String reason,
                                   Boolean halfDay, Boolean medicalCertificate) {}

    public record CancelBody(String reason) {}
}
