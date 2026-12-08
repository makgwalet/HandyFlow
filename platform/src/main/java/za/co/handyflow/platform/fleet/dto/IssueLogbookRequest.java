package za.co.handyflow.platform.fleet.dto;

import java.time.LocalDate;
import java.util.UUID;

/** Dates are optional (the current SA tax year is used); a driver limits the logbook to that driver's trips. */
public record IssueLogbookRequest(LocalDate from, LocalDate to, UUID driverId) {}
