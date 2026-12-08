package za.co.handyflow.platform.fleet.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A fine with what the screen needs to act on it: the last day, the amount owed today, and which actions are open. */
public record FineResponse(
        UUID id, UUID vehicleId, String registration, UUID driverId, String driverName, String driverSource,
        String noticeNumber, String authority, boolean aarto, String offence, Instant offenceAt, String location,
        BigDecimal penaltyAmount, BigDecimal discountedAmount, BigDecimal additionalFees, LocalDate servedOn,
        String stage, String status,
        LocalDate dueBy, Long daysLeft, String urgency, BigDecimal amountDueToday,
        UUID nominatedDriverId, String nominatedName, LocalDate nominatedOn, String nominationReference,
        LocalDate paidOn, BigDecimal paidAmount, String cancelledReason,
        boolean recoverFromDriver, BigDecimal recoveredAmount, LocalDate recoveredOn,
        List<String> nextStatuses, String notes, Instant createdAt
) {}
