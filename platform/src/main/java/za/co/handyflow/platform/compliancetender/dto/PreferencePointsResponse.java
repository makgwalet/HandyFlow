package za.co.handyflow.platform.compliancetender.dto;

import java.math.BigDecimal;

/** {@code system} is null, and every figure zero, when the value is below the level at which preference points apply. */
public record PreferencePointsResponse(
        boolean applies,
        String system,
        BigDecimal pricePoints,
        BigDecimal preferencePoints,
        BigDecimal totalPoints,
        BigDecimal maxPricePoints,
        BigDecimal maxPreferencePoints,
        String note) {}
