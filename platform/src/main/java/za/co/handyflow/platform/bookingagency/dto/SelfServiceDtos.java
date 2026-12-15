package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * What a customer sees from the private link in their booking email. The fields have the same names as the Bookings module's page for its
 * customers, so one web page serves both.
 */
public final class SelfServiceDtos {

    private SelfServiceDtos() {}

    public record ManageResponse(String business, String bookingNumber, String status, String service, String withWhom,
                                 LocalDate date, LocalTime startTime, LocalTime endTime, BigDecimal price,
                                 boolean canCancel, String cancelNote, String policyText, String phone, String email,
                                 boolean canChange) {}

    public record Slot(LocalTime startTime, LocalTime endTime, String label) {}

    public record CancelRequest(@Size(max = 300) String reason) {}

    public record MoveRequest(@NotNull LocalDate date, @NotNull LocalTime startTime) {}
}
