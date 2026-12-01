package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ScopeChangeResponse(boolean open, BigDecimal approvedAmount, BigDecimal proposedAmount, List<Item> items) {
    public record Item(UUID id, String title, String description, BigDecimal extraAmount, BigDecimal extraHours, String status,
                       String decisionNote, UUID decidedBy, Instant decidedAt, Instant createdAt) {}
}
