package za.co.handyflow.platform.bookings.domain.model;

import java.util.Optional;

/**
 * Rules for correcting the details on a booking that has not been finished yet.
 * Pure, so it can be tested without a database.
 */
public final class BookingDetailsRules {
    private BookingDetailsRules() {}

    public record Clean(String name, String email, String phone, String notes) {}
    public record Refusal(String code, String message) {}

    /** Only bookings still in play can be edited; finished ones are history. */
    public static boolean canEdit(String status) {
        return "PENDING".equals(status) || "CONFIRMED".equals(status) || "IN_PROGRESS".equals(status);
    }

    public static Optional<Refusal> check(String status, String name, String email) {
        if (!canEdit(status)) return Optional.of(new Refusal("NOT_EDITABLE", "A " + status.toLowerCase().replace('_', ' ') + " booking can no longer be edited."));
        if (name == null || name.isBlank()) return Optional.of(new Refusal("NO_NAME", "The client's name cannot be empty."));
        if (email != null && !email.isBlank() && !email.trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
            return Optional.of(new Refusal("BAD_EMAIL", "That email address does not look right."));
        return Optional.empty();
    }

    public static Clean clean(String name, String email, String phone, String notes) {
        return new Clean(trim(name), blankToNull(email), blankToNull(phone), blankToNull(notes));
    }

    private static String trim(String s) { return s == null ? null : s.trim(); }
    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
