package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.LocalDateTime;

/**
 * When a waiting (PENDING) booking can be approved or declined. Pure. A booking that is not waiting cannot be decided again; a booking whose
 * time has already passed cannot be approved (it can still be declined, to clear it).
 */
public final class ApprovalRules {

    private ApprovalRules() {}

    public static final String PENDING = "PENDING";

    /** The reason a decision cannot be made, or null. {@code nowLocal} is the time now on the client's own clock. */
    public static String problem(String status, LocalDateTime start, LocalDateTime nowLocal, boolean approve) {
        if (!PENDING.equals(status)) return "NOT_WAITING";
        if (approve && start != null && nowLocal != null && start.isBefore(nowLocal)) return "BOOKING_PAST";
        return null;
    }

    public static String message(String code) {
        return switch (code) {
            case "NOT_WAITING" -> "This booking is not waiting for approval. It may already have been decided.";
            case "BOOKING_PAST" -> "The time of this booking has already passed, so it cannot be approved. You can decline it.";
            default -> "That cannot be done.";
        };
    }

    /** What is stored as the cancellation reason when the client declines. */
    public static String declineReason(String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.length() > 400) t = t.substring(0, 400);
        return t.isEmpty() ? "Declined by the client" : "Declined by the client: " + t;
    }
}
