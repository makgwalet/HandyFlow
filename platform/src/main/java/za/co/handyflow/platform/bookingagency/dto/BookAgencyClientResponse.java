package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record BookAgencyClientResponse(
        UUID id,
        String tradingName,
        String businessType,
        String timezone,
        String contactName,
        String contactEmail,
        String contactPhone,
        LocalDate onboardedAt,
        String status,
        String notes,
        Instant createdAt,
        BigDecimal monthlyRetainerAmount,
        Integer includedBookings,
        BigDecimal extraBookingFee,
        boolean customerReminders,
        boolean requiresApproval
) {}