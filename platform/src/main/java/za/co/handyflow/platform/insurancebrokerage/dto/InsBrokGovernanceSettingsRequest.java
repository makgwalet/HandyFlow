package za.co.handyflow.platform.insurancebrokerage.dto;

import java.math.BigDecimal;

/** How far ahead "ends soon" looks, and an optional yearly hours figure shown as a note (not a target). */
public record InsBrokGovernanceSettingsRequest(int expiryWindowDays, BigDecimal yearlyHoursNote) {}
