package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A complaint from a client. Say what it is about in a few words; do not record identity numbers. */
public record InsBrokComplaintRequest(UUID clientId, LocalDate receivedOn, String subject, String details) {}
