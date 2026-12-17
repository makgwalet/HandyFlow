package za.co.handyflow.platform.pos.dto;

import java.time.Instant;
import java.util.UUID;

/** Shapes for the loyalty programme (L1). */
public final class PosLoyaltyDtos {
    private PosLoyaltyDtos() {}

    public record Settings(boolean enabled) {}

    public record EnrolRequest(UUID customerId) {}

    public record WithdrawRequest(String reason) {}

    public record MemberView(UUID customerId, String customerName, String status, long pointsBalance, Instant enrolledAt, Instant withdrawnAt, String withdrawReason) {}
}
