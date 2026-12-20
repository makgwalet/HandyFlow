package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Pure rules for the Insurance module: data checks, reminder stages, status from dates. No database. */
public final class InsuranceRules {
    private InsuranceRules() {}

    public static final List<String> LINES = List.of("MOTOR", "PROPERTY", "EQUIPMENT", "LIABILITY", "OTHER");
    public static final List<String> ASSET_TYPES = List.of("VEHICLE", "PROPERTY", "EQUIPMENT", "OTHER");
    public static final List<String> FREQUENCIES = List.of("MONTHLY", "QUARTERLY", "ANNUAL");
    public static final List<String> CONTACT_ROLES = List.of("BROKER", "INSURER", "CLAIMS", "ASSESSOR", "OTHER");
    public static final List<String> DOC_TYPES = List.of("SCHEDULE", "CERTIFICATE", "INVOICE", "ENDORSEMENT", "VALUATION", "OTHER");

    /** What a policy costs in a year, from the amount per payment. */
    public static BigDecimal annualPremium(BigDecimal premium, String frequency) {
        if (premium == null) return BigDecimal.ZERO;
        int n = "MONTHLY".equals(frequency) ? 12 : "QUARTERLY".equals(frequency) ? 4 : 1;
        return premium.multiply(BigDecimal.valueOf(n));
    }

    /** Days before the end of cover at which a reminder goes out, largest first. */
    public static final int[] REMINDER_STAGES = {60, 30, 14, 7, 1};

    /** First problem found with a policy's data, or null when it is fine. */
    public static String problem(String line, String assetType, String frequency, BigDecimal premium,
                                 BigDecimal sumInsured, BigDecimal excess, LocalDate start, LocalDate expiry) {
        if (line == null || !LINES.contains(line)) return "Type of cover must be one of " + String.join(", ", LINES);
        if (assetType != null && !assetType.isBlank() && !ASSET_TYPES.contains(assetType)) return "Asset type must be one of " + String.join(", ", ASSET_TYPES);
        if (frequency == null || !FREQUENCIES.contains(frequency)) return "Premium frequency must be one of " + String.join(", ", FREQUENCIES);
        if (premium == null || premium.signum() < 0) return "The premium cannot be negative";
        if (sumInsured != null && sumInsured.signum() < 0) return "The sum insured cannot be negative";
        if (excess != null && excess.signum() < 0) return "The excess cannot be negative";
        if (start == null || expiry == null) return "Both dates are required";
        if (!expiry.isAfter(start)) return "The end date must be after the start date";
        return null;
    }

    /** A policy that has not started yet is SCHEDULED; otherwise ACTIVE. */
    public static String statusForStart(LocalDate start, LocalDate today) {
        return start.isAfter(today) ? "SCHEDULED" : "ACTIVE";
    }

    /** Cover lasts through its last day, so it only counts as expired the day after. */
    public static boolean isExpired(LocalDate expiry, LocalDate today) {
        return expiry.isBefore(today);
    }

    /**
     * The reminder stage to send today, or null if none. A stage is the smallest of 60/30/14/7/1 that is still at least
     * the days left. It goes out once: only when it is lower than the last stage already sent.
     */
    public static Integer reminderStageDue(LocalDate expiry, LocalDate today, Integer lastStageSent) {
        long left = ChronoUnit.DAYS.between(today, expiry);
        if (left < 0 || left > REMINDER_STAGES[0]) return null;
        int stage = REMINDER_STAGES[0];
        for (int s : REMINDER_STAGES) if (s >= left) stage = s;
        return (lastStageSent == null || stage < lastStageSent) ? stage : null;
    }

    public static String daysLeftText(LocalDate expiry, LocalDate today) {
        long left = ChronoUnit.DAYS.between(today, expiry);
        if (left <= 0) return "today (its last day of cover)";
        return left == 1 ? "tomorrow" : "in " + left + " days";
    }
}
