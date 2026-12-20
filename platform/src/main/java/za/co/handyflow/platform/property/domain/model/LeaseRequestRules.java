package za.co.handyflow.platform.property.domain.model;

import java.time.LocalDate;

/** Rules for a tenant's renewal or termination request from the portal (PR-19). Pure; no database. */
public final class LeaseRequestRules {
    private LeaseRequestRules() {}

    public static final int NOTICE_BUSINESS_DAYS = 20;   // CPA s14: 20 business days' written notice to cancel

    public static boolean isKind(String k) { return "RENEWAL".equals(k) || "TERMINATION".equals(k); }

    /** Null when fine, otherwise the plain reason the request cannot be sent. */
    public static String problem(String kind, LocalDate wanted, LocalDate today, LocalDate currentEnd, String note, SaCalendar cal) {
        if (!isKind(kind)) return "Choose renew or end my lease.";
        if (wanted == null) return "Please give a date.";
        if (note != null && note.length() > 1000) return "Please keep the note under 1000 characters.";
        if ("TERMINATION".equals(kind)) {
            LocalDate earliest = cal.plus(today, NOTICE_BUSINESS_DAYS);
            if (wanted.isBefore(earliest))
                return "The earliest end date is " + earliest + ", because " + NOTICE_BUSINESS_DAYS + " business days' notice is needed.";
            return null;
        }
        if (!wanted.isAfter(today)) return "The new end date must be in the future.";
        if (currentEnd != null && !wanted.isAfter(currentEnd)) return "The new end date must be after the current end date (" + currentEnd + ").";
        if (wanted.isAfter(today.plusYears(5))) return "The new end date is too far ahead.";
        return null;
    }

    /** Null when staff may answer the request. A decline needs a reason the tenant will read. */
    public static String decisionProblem(String status, boolean accept, String note) {
        if (!"PENDING".equals(status)) return "This request has already been answered or withdrawn.";
        if (!accept && (note == null || note.isBlank())) return "Please give the tenant a reason when declining.";
        if (note != null && note.length() > 1000) return "Please keep the note under 1000 characters.";
        return null;
    }
}
