package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.util.Set;

/** Rules for permits to work and site inductions. Pure, so they can be tested without Spring. */
public final class PermitRules {
    private PermitRules() {}

    public static final Set<String> TYPES = Set.of("HOT_WORK", "HEIGHTS", "CONFINED_SPACE", "EXCAVATION", "ELECTRICAL", "LIFTING", "OTHER");

    /** Why a permit cannot be issued as asked, or null. */
    public static String permitProblem(String type, LocalDate from, LocalDate until, String holder) {
        if (type == null || !TYPES.contains(type)) return "Unknown permit type";
        if (holder == null || holder.isBlank()) return "Name the person the permit is issued to";
        if (from == null || until == null) return "Give the dates the permit is valid";
        if (until.isBefore(from)) return "The permit cannot end before it starts";
        return null;
    }

    /** What the permit looks like today: ISSUED permits past their end date show EXPIRED, and ones not yet started show PENDING. */
    public static String effectiveStatus(String status, LocalDate from, LocalDate until, LocalDate today) {
        if (!"ISSUED".equals(status)) return status;
        if (until.isBefore(today)) return "EXPIRED";
        if (from.isAfter(today)) return "PENDING";
        return "ACTIVE";
    }

    /** Why a permit cannot be closed or cancelled, or null. Only an issued permit can be. */
    public static String closeProblem(String status) {
        return "ISSUED".equals(status) ? null : "Only an issued permit can be closed or cancelled";
    }

    /** NONE (no expiry set), VALID, EXPIRING (within 30 days) or EXPIRED. */
    public static String inductionState(LocalDate validUntil, LocalDate today) {
        if (validUntil == null) return "NONE";
        if (validUntil.isBefore(today)) return "EXPIRED";
        if (!validUntil.isAfter(today.plusDays(30))) return "EXPIRING";
        return "VALID";
    }

    public static String inductionProblem(String person, LocalDate on, LocalDate until) {
        if (person == null || person.isBlank()) return "Name the person";
        if (on == null) return "Give the induction date";
        if (until != null && until.isBefore(on)) return "The induction cannot expire before it happened";
        return null;
    }
}
