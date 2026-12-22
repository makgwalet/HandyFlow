package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class DeductionDtos {

    private DeductionDtos() {}

    public record AddRequest(String kind, String description, BigDecimal instalment, BigDecimal totalOwed, LocalDate startDate, Integer priority, String consentRef) {}

    public record ChangeRequest(String reason) {}

    public record InstalmentRequest(BigDecimal instalment, String reason) {}

    public record View(UUID id, UUID employeeId, String employeeName, String kind, String kindLabel, String description, BigDecimal instalment,
                       BigDecimal totalOwed, BigDecimal taken, BigDecimal balance, LocalDate startDate, int priority, String consentRef, String status,
                       int files, Instant createdAt, Instant endedAt, String endReason) {}

    public record Event(String event, String detail, String reason, Instant at) {}

    public record Detail(View deduction, List<Event> events) {}
}
