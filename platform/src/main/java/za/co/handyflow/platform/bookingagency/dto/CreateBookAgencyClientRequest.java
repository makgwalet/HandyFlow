package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;

public record CreateBookAgencyClientRequest(
        @NotBlank String tradingName,
        String businessType,
        String timezone,
        String contactName,
        @Email String contactEmail,
        String contactPhone,
        @DecimalMin("0.00") BigDecimal monthlyRetainerAmount,
        @jakarta.validation.constraints.Min(0) @jakarta.validation.constraints.Max(1000000) Integer includedBookings,
        @DecimalMin("0.00") @jakarta.validation.constraints.DecimalMax("1000000.00") BigDecimal extraBookingFee,
        Boolean customerReminders,
        Boolean requiresApproval,
        /** On an edit: true clears the retainer, included bookings and extra fee that are left blank (blank otherwise means unchanged). */
        Boolean clearBlankBilling,
        String notes
) {}