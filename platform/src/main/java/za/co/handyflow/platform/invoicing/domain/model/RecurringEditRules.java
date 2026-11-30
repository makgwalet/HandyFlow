package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/** What may be changed on a recurring schedule that is already running. Each method returns a message for the person, or null when it is fine. Pure. */
public final class RecurringEditRules {
    private RecurringEditRules() {}

    public static String statusProblem(String status) {
        return "CANCELLED".equals(status) ? "A cancelled schedule cannot be changed" : null;
    }

    public static String detailsProblem(String title, Instant startDate, Instant endDate, boolean hasCustomer, String walkinName, String walkinEmail) {
        if (title == null || title.isBlank()) return "Give the schedule a title";
        if (title.trim().length() > 255) return "The title can be at most 255 characters";
        if (endDate != null && startDate != null && !endDate.isAfter(startDate)) return "The end date must be after the start date";
        if (!hasCustomer) {
            if (walkinName == null || walkinName.isBlank()) return "A walk-in client needs a name";
            if (walkinEmail != null && !walkinEmail.isBlank() && !EmailOutboxRules.deliverable(walkinEmail)) return "That email address does not look right";
        }
        return null;
    }

    public static String lineProblem(String description, String unit, BigDecimal quantity, BigDecimal unitPrice) {
        if (description == null || description.isBlank()) return "Give the line a description";
        if (unit == null || unit.isBlank()) return "Give the line a unit";
        if (quantity == null || quantity.signum() <= 0) return "The quantity must be above zero";
        if (unitPrice == null || unitPrice.signum() < 0) return "The price cannot be negative";
        return null;
    }

    /** Variable-hours contracts are priced by the hourly rate, not by lines. */
    public static String lineEditProblem(boolean variableHours) {
        return variableHours ? "This contract is priced by its hourly rate, so it has no lines to change" : null;
    }

    public static String removeProblem(int lineCount) {
        return lineCount <= 1 ? "A schedule needs at least one line. Add the new line first, then remove this one" : null;
    }
}
