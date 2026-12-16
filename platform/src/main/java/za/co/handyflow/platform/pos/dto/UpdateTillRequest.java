package za.co.handyflow.platform.pos.dto;

/** Either field may be null to leave it unchanged. */
public record UpdateTillRequest(String name, Boolean active) {}
