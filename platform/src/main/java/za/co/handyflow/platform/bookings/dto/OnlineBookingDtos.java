package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Everything the public booking page and the owner's settings screen send and receive. */
public final class OnlineBookingDtos {

    private OnlineBookingDtos() {}

    // ── Owner's settings ──────────────────────────────────────────────────────

    public record SettingsResponse(boolean enabled, boolean requireApproval, int cancelCutoffHours, String introText, String policyText,
                                   String slug, String pageUrl) {}

    public record SettingsRequest(boolean enabled, boolean requireApproval,
                                  @Min(0) @Max(720) int cancelCutoffHours,
                                  @Size(max = 500) String introText, @Size(max = 1000) String policyText) {}

    // ── The public page ───────────────────────────────────────────────────────

    public record PublicService(UUID id, String name, String description, int durationMinutes, BigDecimal price, List<UUID> staffIds) {}

    public record PublicStaff(UUID id, String name) {}

    public record PublicBusiness(String name, String phone, String email, String introText, String policyText, boolean requiresApproval,
                                 String cancelNote, List<PublicService> services, List<PublicStaff> staff) {}

    public record PublicSlot(LocalTime startTime, LocalTime endTime, String label) {}

    public record PublicBookRequest(@NotNull UUID serviceId, UUID staffId, @NotNull LocalDate date, @NotNull LocalTime startTime,
                                    @NotNull @Size(max = 200) String name, @NotNull @Size(max = 200) String email, @Size(max = 30) String phone,
                                    @Size(max = 1000) String notes, boolean consent,
                                    /** Hidden box that real people never fill in. */ @Size(max = 200) String website) {}

    public record PublicBookResponse(String bookingNumber, String status, String manageToken, String message) {}

    // ── The customer's own booking ────────────────────────────────────────────

    public record ManageResponse(String business, String bookingNumber, String status, String service, String withWhom,
                                 LocalDate date, LocalTime startTime, LocalTime endTime, BigDecimal price,
                                 boolean canCancel, String cancelNote, String policyText, String phone, String email,
                                 boolean canChange) {}

    public record ManageCancelRequest(@Size(max = 300) String reason) {}

    /** The customer moves their own booking to another free time. The service, the person and the length stay the same. */
    public record ManageMoveRequest(@jakarta.validation.constraints.NotNull LocalDate date, @jakarta.validation.constraints.NotNull LocalTime startTime) {}
}
