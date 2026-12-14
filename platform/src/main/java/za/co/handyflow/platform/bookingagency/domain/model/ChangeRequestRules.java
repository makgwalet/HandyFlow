package za.co.handyflow.platform.bookingagency.domain.model;

import java.time.LocalDateTime;

/** When a client may ask the agency to cancel or move a booking. Pure. The agency still decides; nothing changes by itself. */
public final class ChangeRequestRules {

    private ChangeRequestRules() {}

    public static final String CANCEL = "CANCEL";
    public static final String RESCHEDULE = "RESCHEDULE";
    public static final int NOTE_MAX = 400;

    /** The reason the request cannot be made, or null. {@code nowLocal} is the time now on the client's own clock. */
    public static String problem(String status, LocalDateTime start, LocalDateTime nowLocal, String openRequest, String type, String note) {
        if (!CANCEL.equals(type) && !RESCHEDULE.equals(type)) return "BAD_TYPE";
        if (!"CONFIRMED".equals(status)) return "NOT_CONFIRMED";
        if (start != null && nowLocal != null && !start.isAfter(nowLocal)) return "BOOKING_PAST";
        if (openRequest != null) return "ALREADY_REQUESTED";
        String n = note == null ? "" : note.trim();
        if (n.length() > NOTE_MAX) return "NOTE_TOO_LONG";
        if (RESCHEDULE.equals(type) && n.isEmpty()) return "NOTE_REQUIRED";
        return null;
    }

    public static String message(String code) {
        return switch (code) {
            case "BAD_TYPE" -> "Choose whether to cancel or move the booking.";
            case "NOT_CONFIRMED" -> "Only a confirmed booking can be changed. This one is not confirmed.";
            case "BOOKING_PAST" -> "This booking has already started or passed, so it cannot be changed.";
            case "ALREADY_REQUESTED" -> "A change has already been asked for on this booking. Your agency will be in touch.";
            case "NOTE_TOO_LONG" -> "Please keep the message under " + NOTE_MAX + " characters.";
            case "NOTE_REQUIRED" -> "Please say when you would like the booking moved to.";
            default -> "That cannot be done.";
        };
    }

    public static String clean(String note) {
        String n = note == null ? "" : note.trim();
        return n.isEmpty() ? null : n;
    }
}
