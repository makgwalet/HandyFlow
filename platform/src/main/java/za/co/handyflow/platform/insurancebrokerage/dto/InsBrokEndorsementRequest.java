package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A mid-term change to a policy. The premium change is a note of what the insurer quoted (negative for a reduction); it is not applied to the policy. */
public record InsBrokEndorsementRequest(UUID policyId, String endorsementType, LocalDate effectiveDate, String description, BigDecimal premiumChange) {}
