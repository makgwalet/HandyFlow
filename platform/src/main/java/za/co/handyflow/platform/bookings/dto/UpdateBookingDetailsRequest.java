package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corrects who the booking is for and its notes. Time, service and person change through reschedule. */
public record UpdateBookingDetailsRequest(
        @NotBlank @Size(max = 200) String clientName,
        @Size(max = 200) String clientEmail,
        @Size(max = 30) String clientPhone,
        @Size(max = 2000) String notes
) {}
