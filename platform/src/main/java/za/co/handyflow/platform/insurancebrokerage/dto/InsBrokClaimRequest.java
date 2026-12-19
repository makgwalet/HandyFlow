package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A claim the brokerage is helping with. The amount is a note of what was claimed; nothing is paid or posted from it. */
public record InsBrokClaimRequest(UUID policyId, LocalDate incidentDate, String description, BigDecimal amountClaimed) {}
