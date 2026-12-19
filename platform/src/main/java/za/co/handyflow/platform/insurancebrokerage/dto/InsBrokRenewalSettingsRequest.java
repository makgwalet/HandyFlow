package za.co.handyflow.platform.insurancebrokerage.dto;

/** How many days before expiry a policy appears on the renewals list. */
public record InsBrokRenewalSettingsRequest(Integer lookaheadDays) {}
