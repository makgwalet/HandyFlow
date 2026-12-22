package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TravelElectionDtos {

    private TravelElectionDtos() {}

    /** A blank taxablePercent removes the employee's own share, so the tax year's share applies again. */
    public record SetRequest(BigDecimal taxablePercent, String reason) {}

    public record Person(UUID employeeId, String employeeName, BigDecimal travelAllowance, BigDecimal taxablePercent, Instant setAt) {}

    public record View(List<Person> people, String note) {}
}
