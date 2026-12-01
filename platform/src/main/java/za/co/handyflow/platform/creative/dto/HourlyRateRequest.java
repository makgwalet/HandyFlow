package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

import java.math.BigDecimal;

/** The job's default hourly cost rate; empty clears it. */
public record HourlyRateRequest(@DecimalMin("0") @DecimalMax("100000") BigDecimal rate) {}
