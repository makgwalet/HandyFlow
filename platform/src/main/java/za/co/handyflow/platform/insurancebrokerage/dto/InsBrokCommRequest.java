package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;

/** A note about a contact with a client. Say what was discussed in a few lines; do not record identity numbers. */
public record InsBrokCommRequest(LocalDate occurredOn, String channel, String summary, LocalDate followUpOn) {}
