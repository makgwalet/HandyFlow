package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

/** The Property module's plain rules, kept free of Spring and the database so they can be tested on their own. */
public final class PropertyRules {
    private PropertyRules() {}

    /** Notices go out this many days before the end date, most urgent last. */
    public static final int[] EXPIRY_THRESHOLDS_DESC = {90, 60, 30};

    /** Null when the dates are fine, otherwise a sentence for the user. */
    public static String leaseDatesProblem(LocalDate start, LocalDate end) {
        if (start == null) return "A start date is needed.";
        if (end != null && !end.isAfter(start)) return "The end date must be after the start date.";
        return null;
    }

    /** A renewal must end after today and after the current end date (a month-to-month lease has none). */
    public static String renewalProblem(LocalDate currentEnd, LocalDate newEnd, LocalDate today) {
        if (newEnd == null) return "A new end date is needed.";
        if (!newEnd.isAfter(today)) return "The new end date must be in the future.";
        if (currentEnd != null && !newEnd.isAfter(currentEnd)) return "The new end date must be after the current end date (" + currentEnd + ").";
        return null;
    }

    /** Null when the payment can be recorded, otherwise a sentence for the user. */
    public static String paymentProblem(String status, BigDecimal balance, BigDecimal amount, LocalDate paidDate, LocalDate today) {
        if ("PAID".equals(status)) return "This month is already paid in full.";
        if ("WAIVED".equals(status)) return "This month was waived, so there is nothing to pay.";
        if (amount == null || amount.signum() <= 0) return "The amount must be more than zero.";
        if (amount.compareTo(balance) > 0) return "That is more than is owed (" + balance.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + ").";
        if (paidDate != null && paidDate.isAfter(today)) return "The paid date cannot be in the future.";
        return null;
    }

    /**
     * The bucket a lease is in: the smallest of 30, 60, 90 that is not below the days left (61 days left is the 90 bucket, 60 is the 60 bucket,
     * 12 is the 30 bucket), or null when it is further away than 90 days. (The old scheduler took the first match from 90 downwards, so every
     * lease stayed in the 90 bucket and only ever got one notice.)
     */
    public static Integer expiryThreshold(long daysRemaining) {
        for (int i = EXPIRY_THRESHOLDS_DESC.length - 1; i >= 0; i--) {
            if (daysRemaining <= EXPIRY_THRESHOLDS_DESC[i]) return EXPIRY_THRESHOLDS_DESC[i];
        }
        return null;
    }

    /** True only when the lease has moved into a more urgent bucket than the last one a notice was sent for. */
    public static boolean shouldNotify(Integer lastNoticeDays, int threshold) {
        return lastNoticeDays == null || threshold < lastNoticeDays;
    }

    /** A lease whose end date has passed gets no "x days left" notice; it is rolled to month to month instead. */
    public static boolean endedBefore(LocalDate end, LocalDate today) {
        return end != null && end.isBefore(today);
    }

    /**
     * The same payment and the same running total give the same key, so a retry from the posting queue cannot post twice,
     * while a second part-payment (a different running total) is a different key.
     */
    public static UUID paymentPostingId(UUID paymentId, BigDecimal totalPaidAfter) {
        String s = paymentId + ":" + totalPaidAfter.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        return UUID.nameUUIDFromBytes(s.getBytes(StandardCharsets.UTF_8));
    }

    /** Commercial rent is VAT-standard-rated; the ledger posting for it is not built yet, so it is not posted. */
    public static boolean isCommercial(String propertyType) {
        return propertyType != null && propertyType.trim().toUpperCase().startsWith("COMMERCIAL");
    }

    /** Day of the month with its ordinal: 1st, 2nd, 3rd, 4th, 11th, 12th, 13th, 21st, 22nd, 23rd, 31st. */
    public static String ordinal(int n) {
        int mod100 = n % 100;
        if (mod100 >= 11 && mod100 <= 13) return n + "th";
        return switch (n % 10) { case 1 -> n + "st"; case 2 -> n + "nd"; case 3 -> n + "rd"; default -> n + "th"; };
    }
}
