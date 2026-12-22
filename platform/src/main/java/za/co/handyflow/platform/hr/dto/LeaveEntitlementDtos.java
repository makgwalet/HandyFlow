package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class LeaveEntitlementDtos {

    private LeaveEntitlementDtos() {}

    /** A null figure means "use the next level" (the company's, then the standard 15 / 30 / 3). */
    public record SetRequest(BigDecimal annualDays, BigDecimal sickDays, BigDecimal familyDays, Boolean countBySchedule, String reason) {}

    public record Company(BigDecimal annualDays, BigDecimal sickDays, BigDecimal familyDays, boolean countBySchedule, Instant setAt) {}

    /** One employee's own figures, and what is in force for them. */
    public record Person(UUID employeeId, String employeeName, BigDecimal annualDays, BigDecimal sickDays, BigDecimal familyDays,
                         BigDecimal inForceAnnual, BigDecimal inForceSick, BigDecimal inForceFamily, Instant setAt) {}

    public record View(Company company, List<Person> people, String note) {}
}
