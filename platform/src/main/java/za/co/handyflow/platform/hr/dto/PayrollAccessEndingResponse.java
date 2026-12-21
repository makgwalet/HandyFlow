package za.co.handyflow.platform.hr.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Roles that can still do payroll work only through the old permissions, which stop working after the end date. */
public record PayrollAccessEndingResponse(LocalDate endsOn, boolean stillOpen, long daysLeft, int peopleAffected, List<Role> roles) {
    /** loses is a list of "read", "prepare" and "export". */
    public record Role(UUID roleId, String roleName, int usersInRole, List<String> loses) {}
}
