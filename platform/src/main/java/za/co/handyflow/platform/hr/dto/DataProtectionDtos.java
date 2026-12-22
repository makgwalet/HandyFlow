package za.co.handyflow.platform.hr.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class DataProtectionDtos {

    private DataProtectionDtos() {}

    /** One column and how many stored values are still in plain text. Issued tax certificates are never edited, so they stay as issued. */
    public record ColumnStatus(String column, long plain, boolean editable) {}

    public record Status(List<ColumnStatus> columns, long employeesWithoutHash) {}

    public record Result(List<ColumnStatus> before, long encrypted, long cleared, long hashed, long changeRequests, boolean more) {}

    /** The company's retention period, or null years while it is switched off. */
    public record Retention(Integer years, Instant setAt, int minimumYears) {}

    public record SetRequest(Integer years, String reason) {}

    public record Leaver(UUID employeeId, String employeeNumber, String name, LocalDate endDate, LocalDate eligibleFrom, boolean due, boolean anonymised) {}

    public record RetentionView(Retention retention, List<Leaver> leavers) {}
}
