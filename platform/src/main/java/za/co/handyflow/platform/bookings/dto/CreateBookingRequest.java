package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record CreateBookingRequest(
        @NotNull UUID serviceId,
        UUID staffId,
        UUID customerId,
        @NotBlank @Size(max = 200) String clientName,
        @Email @Size(max = 200) String clientEmail,
        @Size(max = 30) String clientPhone,
        @NotNull LocalDate bookingDate,
        @NotNull LocalTime startTime,
        @Size(max = 2000) String notes
) {}