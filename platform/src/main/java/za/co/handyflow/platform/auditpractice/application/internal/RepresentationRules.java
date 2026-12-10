package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;

/** Rules for management representation letters: the firm writes the text; the system only tracks its state. */
public final class RepresentationRules {
    private RepresentationRules() {}

    public static String bodyProblem(String body) {
        if (body == null || body.isBlank()) return "Write the letter";
        if (body.length() > 50_000) return "The letter is too long (50 000 characters at most)";
        return null;
    }

    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "A requested letter cannot be changed; write a new version";
    }

    public static String requestProblem(String status, LocalDate on, LocalDate today) {
        if (!"DRAFT".equals(status)) return "Only a draft can be requested";
        if (on == null) return "Give the date it was sent to management";
        if (on.isAfter(today)) return "The date cannot be in the future";
        return null;
    }

    public static String receivedProblem(String status, LocalDate requestedOn, LocalDate signedOn, String name, LocalDate today) {
        if (!"REQUESTED".equals(status)) return "Only a requested letter can be recorded as received";
        if (name == null || name.isBlank()) return "Say who signed for management";
        if (signedOn == null) return "Give the date it was signed";
        if (signedOn.isAfter(today)) return "The signing date cannot be in the future";
        if (requestedOn != null && signedOn.isBefore(requestedOn)) return "It cannot be signed before it was sent";
        return null;
    }

    public static String declinedProblem(String status, String reason) {
        if (!"REQUESTED".equals(status)) return "Only a requested letter can be recorded as declined";
        if (reason == null || reason.isBlank()) return "Record what management said";
        return null;
    }
}
