package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class RecurringEarningDtos {

    private RecurringEarningDtos() {}

    public record AddRequest(String description, BigDecimal amount, LocalDate startDate, LocalDate endDate, String basis) {}

    public record ChangeRequest(String reason) {}

    public record AmountRequest(BigDecimal amount, String reason) {}

    public record View(UUID id, UUID employeeId, String employeeName, String description, BigDecimal amount, LocalDate startDate, LocalDate endDate,
                       String basis, String status, Instant createdAt, Instant endedAt, String endReason) {}

    public record Event(String event, String detail, String reason, Instant at) {}

    public record Detail(View earning, List<Event> events) {}
}
