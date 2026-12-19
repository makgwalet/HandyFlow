package za.co.handyflow.platform.insurancebrokerage.dto;

/** What happened at renewal: RENEWED, MOVED, DECLINED or LAPSED. Say why, unless it was renewed. Do not record identity numbers. */
public record InsBrokRenewalOutcomeRequest(String outcome, String note) {}
