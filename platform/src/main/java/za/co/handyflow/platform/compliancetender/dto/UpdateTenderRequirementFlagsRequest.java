package za.co.handyflow.platform.compliancetender.dto;

/** {@code reason} is needed to make a mandatory or disqualifying line optional: a requirement is not downgraded silently. */
public record UpdateTenderRequirementFlagsRequest(boolean mandatory, boolean disqualifying, String reason) {}
