package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;

/** A possible client. Name and contact details only: do not record identity numbers here. */
public record InsBrokLeadRequest(String name, String leadType, String contactName, String email, String phone,
                                 String source, String interest, BigDecimal expectedPremium, String notes) {}
