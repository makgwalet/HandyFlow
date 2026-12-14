package za.co.handyflow.platform.bookings.dto;

public record CancelBookingRequest(@jakarta.validation.constraints.Size(max = 500) String reason) {}