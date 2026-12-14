package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for the diary: weekly hours, closures, availability, cancel and reschedule. */
public final class ScheduleDtos {
    private ScheduleDtos() {}

    /** One working day. weekday 1 = Monday ... 7 = Sunday. The break is optional. */
    public record DayHours(@Min(1) @Max(7) int weekday, @NotNull LocalTime openTime, @NotNull LocalTime closeTime,
                           LocalTime breakStart, LocalTime breakEnd) {}

    /** The full week for a resource. An empty list means "go back to the single start and end time on every day". */
    public record SetWeeklyHoursRequest(@Valid @NotNull List<DayHours> days) {}

    public record WeeklyHoursResponse(UUID resourceId, boolean custom, List<DayHours> days) {}

    public record CreateClosureRequest(UUID resourceId, @NotNull LocalDate dateFrom, @NotNull LocalDate dateTo, @Size(max = 200) String reason) {}

    public record ClosureResponse(UUID id, UUID clientId, UUID resourceId, String resourceName, LocalDate dateFrom, LocalDate dateTo, String reason) {}

    public record FreeSlots(UUID resourceId, String resourceName, List<LocalTime> starts) {}

    public record AvailabilityResponse(UUID clientId, UUID offeringId, LocalDate date, int durationMinutes, int bufferMinutes, List<FreeSlots> resources) {}

    public record CancelBookingRequest(@Size(max = 300) String reason) {}

    public record RescheduleBookingRequest(@NotNull LocalDateTime startDatetime, UUID resourceId) {}
}
