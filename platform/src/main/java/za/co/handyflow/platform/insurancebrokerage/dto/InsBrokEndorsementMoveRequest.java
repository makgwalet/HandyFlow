package za.co.handyflow.platform.insurancebrokerage.dto;

/** Moves an endorsement on: SUBMITTED, CONFIRMED (needs the insurer's reference) or DECLINED (needs a reason). */
public record InsBrokEndorsementMoveRequest(String status, String insurerReference, String reason) {}
