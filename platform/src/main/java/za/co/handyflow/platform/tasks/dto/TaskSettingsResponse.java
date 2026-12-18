package za.co.handyflow.platform.tasks.dto;

/** Company-wide Tasks settings. dailyDigest is false until an administrator turns it on. */
public record TaskSettingsResponse(boolean dailyDigest) {}
