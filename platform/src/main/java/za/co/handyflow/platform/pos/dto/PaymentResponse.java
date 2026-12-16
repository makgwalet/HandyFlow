package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One payment record of a sale or refund. Empty for sales made before records were kept. */
public record PaymentResponse(UUID id, String direction, String method, BigDecimal amount, BigDecimal amountTendered,
                              BigDecimal change, String providerRef, String status, UUID originalPaymentId, Instant createdAt) {}
