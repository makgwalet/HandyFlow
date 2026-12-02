package za.co.handyflow.platform.desk.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.desk.dto.CreateTicketRequest;
import za.co.handyflow.platform.shared.HandyFlowException;

/**
 * Cleans a ticket submitted through the anonymous portal. An anonymous caller may describe a problem;
 * they may not set the queue, priority, assignee or customer link, because those drive staff
 * emails, SLA clocks and reports. Pure and static so it is easy to test.
 */
public final class PublicTicketIntake {

    static final int MAX_NAME = 200, MAX_EMAIL = 254, MAX_PHONE = 50, MAX_SUBJECT = 200, MAX_DESCRIPTION = 10_000;

    private PublicTicketIntake() {}

    public static CreateTicketRequest sanitise(CreateTicketRequest in) {
        String name = trimTo("Name", in.requesterName(), MAX_NAME, true);
        String email = trimTo("Email", in.requesterEmail(), MAX_EMAIL, false);
        if (email != null && !email.matches("^[^@\\s<>\"]+@[^@\\s<>\"]+\\.[^@\\s<>\"]+$")) {
            throw bad("Email address is not valid");
        }
        String phone = trimTo("Phone", in.requesterPhone(), MAX_PHONE, false);
        String subject = trimTo("Subject", in.subject(), MAX_SUBJECT, true);
        String description = trimTo("Description", in.description(), MAX_DESCRIPTION, true, false);
        // channel HELPDESK, priority NORMAL, no customer link, no assignee: staff set those after triage.
        return new CreateTicketRequest("HELPDESK", name, email, phone, null, subject, description,
                in.categoryId(), "NORMAL", null);
    }

    /** A customer reply body, trimmed and length-checked. */
    public static String replyBody(String body) {
        return trimTo("Reply", body, MAX_DESCRIPTION, true, false);
    }

    /** A customer display name for a reply; blank becomes "Customer". */
    public static String replyAuthor(String name) {
        String n = trimTo("Name", name, MAX_NAME, false);
        return n == null ? "Customer" : n;
    }

    private static String trimTo(String label, String v, int max, boolean required) {
        return trimTo(label, v, max, required, true);
    }

    private static String trimTo(String label, String v, int max, boolean required, boolean singleLine) {
        String t = v == null ? null : v.strip();
        if (t != null && singleLine) t = t.replaceAll("[\\r\\n\\t]+", " ");
        if (t == null || t.isEmpty()) {
            if (required) throw bad(label + " is required");
            return null;
        }
        if (t.length() > max) throw bad(label + " is too long (maximum " + max + " characters)");
        return t;
    }

    private static HandyFlowException bad(String m) {
        return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "DESK_INVALID_INPUT");
    }
}
