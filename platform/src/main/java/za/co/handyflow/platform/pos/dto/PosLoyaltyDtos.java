package za.co.handyflow.platform.pos.dto;

import java.time.Instant;
import java.util.UUID;

/** Shapes for the loyalty programme (L1). */
public final class PosLoyaltyDtos {
    private PosLoyaltyDtos() {}

    public record Settings(boolean enabled, java.math.BigDecimal earnRate) {}

    public record EnrolRequest(UUID customerId) {}

    public record EarnResult(java.util.UUID saleId, long points, String skipped) {}

    public record ReverseResult(java.util.UUID saleId, long points, long shortfall, String skipped) {}

    public record PointsEntryView(String type, long points, String reason, Instant at) {}

    public record WithdrawRequest(String reason) {}

    public record MemberView(UUID customerId, String customerName, String status, long pointsBalance, Instant enrolledAt, Instant withdrawnAt, String withdrawReason) {}
}
