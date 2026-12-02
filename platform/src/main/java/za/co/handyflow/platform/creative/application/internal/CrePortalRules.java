package za.co.handyflow.platform.creative.application.internal;

import java.util.List;
import java.util.UUID;

/** Rules for the client portal link. Pure. */
public final class CrePortalRules {

    private CrePortalRules() {}

    public static final int DEFAULT_DAYS = 30;
    public static final int MIN_DAYS = 1;
    public static final int MAX_DAYS = 365;

    /** Days the link lives: 30 when none is given, otherwise 1 to 365. Null when out of range. */
    public static Integer days(Integer requested) {
        if (requested == null) return DEFAULT_DAYS;
        return requested >= MIN_DAYS && requested <= MAX_DAYS ? requested : null;
    }

    /** What the link holder is told the job is called, without exposing the full internal id. */
    public static String reference(UUID jobId) {
        return "JOB-" + jobId.toString().substring(0, 8).toUpperCase();
    }

    public record Step(String status, String token) {}

    /**
     * The approval-link token the portal may act with, or null. Only a proof waiting on exactly one person can be decided from the portal: with several
     * approvers, each person has their own emailed link and a shared page must not decide for the others.
     */
    public static String actionableToken(String requestStatus, List<Step> steps) {
        if (steps == null || steps.size() != 1) return null;
        if ("APPROVED".equals(requestStatus) || "REJECTED".equals(requestStatus) || "CANCELLED".equals(requestStatus)) return null;
        Step s = steps.get(0);
        return "PENDING".equals(s.status()) && s.token() != null && !s.token().isBlank() ? s.token() : null;
    }

    /** Clients see their own words by name and the studio's as the studio, never a staff member's name. */
    public static String commentAuthor(String authorType, String authorName, String companyName) {
        return "TEAM".equals(authorType) ? companyName : (authorName == null || authorName.isBlank() ? "Client" : authorName);
    }
}
