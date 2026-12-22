package za.co.handyflow.platform.hr.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class ParentalPoolDtos {
    private ParentalPoolDtos() {}

    public record CreateRequest(String label, BigDecimal totalDays, String reason) {}
    public record TotalRequest(BigDecimal totalDays, String reason) {}
    public record AllocateRequest(UUID employeeId, BigDecimal days, String reason) {}
    public record ActionRequest(String reason) {}

    public record Member(UUID employeeId, String employeeName, String employeeNumber, BigDecimal allocatedDays, BigDecimal appliedDays, BigDecimal toPutOnBalance) {}
    public record Pool(UUID id, String label, BigDecimal totalDays, BigDecimal allocatedDays, BigDecimal leftDays, String status, List<Member> members) {}
    public record Event(String action, String detail, String reason, LocalDateTime at) {}
    public record View(List<Pool> pools, String note) {}
}
