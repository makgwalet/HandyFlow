package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A fee charged to a client. A record only: nothing is invoiced or posted from it. The policy is optional. */
public record InsBrokFeeRequest(UUID clientId, UUID policyId, UUID feeTypeId, BigDecimal amount, LocalDate chargedOn, String reference, String note) {}
