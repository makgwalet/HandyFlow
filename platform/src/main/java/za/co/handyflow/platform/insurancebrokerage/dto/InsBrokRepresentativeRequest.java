package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A person who acts for the brokerage. The reference is whatever staff type; nothing is checked against any regulator. */
public record InsBrokRepresentativeRequest(String personName, UUID userId, String roleTitle, String reference, LocalDate startDate, LocalDate endDate) {}
