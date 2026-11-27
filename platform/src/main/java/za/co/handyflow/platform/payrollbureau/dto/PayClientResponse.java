package za.co.handyflow.platform.payrollbureau.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record PayClientResponse(
        UUID id,
        String tradingName,
        String registrationNumber,
        String payeReference,
        String uifReference,
        String sdlReference,
        String payFrequency,
        Integer payDay,
        String contactName,
        String contactEmail,
        String contactPhone,
        LocalDate onboardedAt,
        String status,
        String notes,
        String address,
        boolean hasLogo,
        Instant createdAt,
        boolean etiClaimable,
        String etiClaimableNote,
        boolean clientApprovalRequired,
        java.math.BigDecimal perEmployeeFee,
        java.math.BigDecimal minimumFeePerRun,
        String consultantName,
        String reviewerName,
        String servicePackage,
        boolean onboarding,
        String payeMethod
) {}