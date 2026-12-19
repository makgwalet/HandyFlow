package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One training entry: what was done, who ran it, when, and how many hours. */
public record InsBrokTrainingRequest(String activity, String provider, LocalDate completedOn, BigDecimal hours) {}
