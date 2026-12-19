package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;

/** Moves a claim on. Settled needs the amount settled; rejected, and closing a claim that was not settled or rejected, need a note. */
public record InsBrokClaimMoveRequest(String status, String insurerReference, BigDecimal amountSettled, String note) {}
