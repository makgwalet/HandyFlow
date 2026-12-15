package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** What the Privacy screen sends and receives. */
public final class PrivacyDtos {

    private PrivacyDtos() {}

    public record Lookup(@Size(max = 200) String email, @Size(max = 40) String phone) {}

    public record ExportRow(String bookingNumber, String date, String startTime, String service, String staff, String status, String price,
                            String name, String email, String phone, String notes, String cancellationReason, String source, String consentAt, String madeAt, boolean removed) {}

    public record ExportResponse(int count, List<ExportRow> bookings) {}

    /** {@code removed}: how many were cleared. {@code kept}: how many were left because the appointment is still to come or under way. */
    public record RemoveResponse(int removed, int kept) {}

    public record RetentionResponse(Integer months) {}

    public record RetentionRequest(@Min(6) @Max(120) Integer months) {}

    public record LogEntry(String userName, String action, String subject, int affected, Instant at) {}
}
