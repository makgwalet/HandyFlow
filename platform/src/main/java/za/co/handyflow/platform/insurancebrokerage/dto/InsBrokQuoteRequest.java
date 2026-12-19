package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One insurer's quote, typed in by staff. */
public record InsBrokQuoteRequest(UUID insurerId, UUID productId, BigDecimal premium, String frequency, BigDecimal excess, BigDecimal sumInsured,
                                  LocalDate receivedOn, LocalDate validUntil, String limits, String exclusions, String conditions, String benefits, String adviserNote) {}
