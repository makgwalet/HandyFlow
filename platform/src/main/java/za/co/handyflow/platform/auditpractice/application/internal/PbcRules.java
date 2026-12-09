package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/** Rules for the client request list (PBC) and the evidence index. Pure, so tested without Spring or a database. */
public final class PbcRules {

    private PbcRules() {}

    public static final Set<String> SOURCES = Set.of("CLIENT", "FIRM", "THIRD_PARTY");
    private static final Set<String> OPEN = Set.of("ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING");

    /** Where a request may go next. Accepted can be reopened by returning it; not available can be asked for again. */
    private static final Map<String, Set<String>> NEXT = Map.of(
            "REQUESTED", Set.of("RECEIVED", "NOT_AVAILABLE"),
            "RECEIVED", Set.of("ACCEPTED", "RETURNED"),
            "RETURNED", Set.of("RECEIVED", "NOT_AVAILABLE"),
            "ACCEPTED", Set.of("RETURNED"),
            "NOT_AVAILABLE", Set.of("REQUESTED"));

    public static Set<String> next(String status) { return NEXT.getOrDefault(status, Set.of()); }

    public static String openProblem(String engagementStatus) {
        return OPEN.contains(engagementStatus) ? null : "Requests and evidence can be changed only while the engagement is accepted and running";
    }

    public static String itemProblem(String title, String description, LocalDate dueDate) {
        if (title == null || title.isBlank()) return "Say what is being requested";
        if (title.trim().length() > 300) return "The request title is too long (300 characters at most)";
        if (description != null && description.length() > 5000) return "The description is too long (5 000 characters at most)";
        return null;
    }

    /** Accepting needs evidence on record; returning and not-available need the reason. */
    public static String moveProblem(String from, String to, String note, int evidenceCount) {
        if (to == null || !NEXT.containsKey(to)) return "Choose a status";
        if (!next(from).contains(to)) return "A request cannot go from " + label(from) + " to " + label(to);
        if ("ACCEPTED".equals(to) && evidenceCount == 0) return "Record the evidence received before accepting";
        if (("RETURNED".equals(to) || "NOT_AVAILABLE".equals(to)) && (note == null || note.isBlank())) return "Say why";
        if (note != null && note.length() > 2000) return "The note is too long (2 000 characters at most)";
        return null;
    }

    public static boolean overdue(String status, LocalDate due, LocalDate today) {
        return due != null && due.isBefore(today) && ("REQUESTED".equals(status) || "RETURNED".equals(status));
    }

    public static String evidenceProblem(String title, String source, String fileName, String fileRef, String description, LocalDate receivedOn, LocalDate today) {
        if (title == null || title.isBlank()) return "Name the evidence";
        if (title.trim().length() > 300) return "The evidence title is too long (300 characters at most)";
        if (source == null || !SOURCES.contains(source)) return "Say where the evidence came from";
        if (blank(fileName) && blank(fileRef) && blank(description)) return "Give the file name, where it is kept, or a description";
        if (receivedOn == null) return "Give the date it was received";
        if (receivedOn.isAfter(today)) return "The date received cannot be in the future";
        return null;
    }

    /** Evidence behind an accepted request stays; return the request first. */
    public static String evidenceRemoveProblem(String pbcStatus) {
        return "ACCEPTED".equals(pbcStatus) ? "This evidence supports an accepted request; return the request first" : null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String label(String s) {
        return switch (s == null ? "" : s) {
            case "REQUESTED" -> "requested";
            case "RECEIVED" -> "received";
            case "ACCEPTED" -> "accepted";
            case "RETURNED" -> "returned";
            case "NOT_AVAILABLE" -> "not available";
            default -> String.valueOf(s);
        };
    }
}
