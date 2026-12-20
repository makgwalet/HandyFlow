package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Pure rules for the register of insurance certificates held for contractors and suppliers. */
public final class CertificateRules {
    private CertificateRules() {}

    public static final List<String> TYPES = List.of("PUBLIC_LIABILITY", "COID", "PROFESSIONAL_INDEMNITY", "CONTRACT_WORKS", "MOTOR", "OTHER");
    public static final int WARN_DAYS = 30;

    public static final String VALID = "VALID", EXPIRING = "EXPIRING", EXPIRED = "EXPIRED";

    public static String state(LocalDate expiry, LocalDate today) {
        if (expiry == null || today == null) return VALID;
        if (expiry.isBefore(today)) return EXPIRED;
        return ChronoUnit.DAYS.between(today, expiry) <= WARN_DAYS ? EXPIRING : VALID;
    }

    /** Days left (negative when past). Null when there is no expiry. */
    public static Long daysLeft(LocalDate expiry, LocalDate today) {
        return expiry == null || today == null ? null : ChronoUnit.DAYS.between(today, expiry);
    }

    public static final List<String> LINK_TYPES = List.of("PROJECT", "CONTRACT");

    /** Null when the link is fine: both parts or neither. */
    public static String linkProblem(String type, String label) {
        boolean t = type != null && !type.isBlank(), l = label != null && !label.isBlank();
        if (!t && !l) return null;
        if (!t || !LINK_TYPES.contains(type)) return "Choose whether this is for a project or a contract";
        if (!l) return "Say which " + type.toLowerCase() + " this is for";
        if (label.trim().length() > 200) return "The project or contract name is too long (200 letters at most)";
        return null;
    }

    /** The reminder stage to keep after a save: a later end date starts the reminders again. */
    public static Integer stageAfterSave(LocalDate oldExpiry, LocalDate newExpiry, Integer stage) {
        return oldExpiry != null && newExpiry != null && newExpiry.isAfter(oldExpiry) ? null : stage;
    }

    /** One line of the reminder message. */
    public static String reminderLine(String contractor, String typeLabel, LocalDate expiry, LocalDate today) {
        long left = ChronoUnit.DAYS.between(today, expiry);
        String when = left <= 0 ? "today (its last day)" : left == 1 ? "tomorrow" : "in " + left + " days";
        return "• " + contractor + " – " + typeLabel + " cover ends " + when + " (" + expiry + ")";
    }

    /** First problem with a certificate being saved, or null. */
    public static String problem(String contractor, String type, BigDecimal coverAmount, LocalDate validFrom, LocalDate expiry) {
        if (contractor == null || contractor.isBlank()) return "Enter the contractor or supplier's name";
        if (contractor.trim().length() > 200) return "The name is too long (200 letters at most)";
        if (type == null || !TYPES.contains(type)) return "Choose the type of cover";
        if (coverAmount != null && coverAmount.signum() < 0) return "The cover amount cannot be negative";
        if (expiry == null) return "Enter the date the cover ends";
        if (validFrom != null && expiry.isBefore(validFrom)) return "The cover cannot end before it starts";
        return null;
    }
}
