package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.UUID;

/** The user who looks after a client. Leave it out to remove the adviser. */
public record InsBrokAdviserRequest(UUID adviserUserId) {}
