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
        String answeringNumber,
        LocalDate onboardedAt,
        String status,
        String notes,
        Instant createdAt,
        BigDecimal monthlyRetainerAmount,
        Integer includedBookings,
        BigDecimal extraBookingFee,
        Integer includedInteractions,
        BigDecimal interactionFee,
        BigDecimal minuteFee,
        boolean customerReminders,
        boolean customerSelfService,
        boolean requiresApproval
) {}