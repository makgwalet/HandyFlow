package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One stock movement as the POS stock screen shows it; the same fields whichever system holds the stock. */
public record StockMovementResponse(UUID id, UUID tenantId, UUID stockItemId, String movementType,
                                    BigDecimal qtyChange, BigDecimal qtyBefore, BigDecimal qtyAfter,
                                    String referenceType, UUID referenceId, String notes,
                                    UUID createdBy, Instant createdAt) {}
