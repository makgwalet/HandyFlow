package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;

/** type is DROP, PAID_OUT or PAID_IN. clientKey is optional: the same key twice on one session records once. */
public record CreateCashMovementRequest(String type, BigDecimal amount, String reason, String clientKey) {}
