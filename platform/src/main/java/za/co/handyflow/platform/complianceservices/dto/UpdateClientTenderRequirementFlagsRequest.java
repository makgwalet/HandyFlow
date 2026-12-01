package za.co.handyflow.platform.complianceservices.dto;

/** {@code reason} is needed to make a mandatory or disqualifying line less strict: a requirement is not downgraded silently. */
public record UpdateClientTenderRequirementFlagsRequest(boolean mandatory, boolean disqualifying, String reason) {}
