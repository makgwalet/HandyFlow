package za.co.handyflow.platform.insurancebrokerage.dto;

import java.time.LocalDate;

/** Marks a fee PAID (with the date) or WAIVED (with a reason). */
public record InsBrokFeeMoveRequest(String status, LocalDate paidOn, String reason) {}
