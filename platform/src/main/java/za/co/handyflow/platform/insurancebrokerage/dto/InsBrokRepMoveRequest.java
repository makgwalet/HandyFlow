package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;

/** Changes a representative's status; ending one needs the end date. */
public record InsBrokRepMoveRequest(String status, LocalDate endDate) {}
