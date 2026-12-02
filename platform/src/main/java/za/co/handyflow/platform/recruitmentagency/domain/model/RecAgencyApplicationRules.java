package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.Map;
import java.util.Set;

/**
 * How a candidate moves while being considered for a role, before anything goes to the client. Pure rules.
 * <p>
 * SUBMITTED is never chosen here: it happens only through the submit action, which runs the agency's consent and agreement checks and
 * creates the placement.
 */
public final class RecAgencyApplicationRules {

    public static final Set<String> STAGES = Set.of("APPLIED", "SCREENING", "SHORTLISTED", "SUBMITTED", "REJECTED", "WITHDRAWN");
    public static final Set<String> FINISHED = Set.of("SUBMITTED", "REJECTED", "WITHDRAWN");
    public static final Set<String> SOURCES = Set.of("REFERRAL", "LINKEDIN", "JOB_BOARD", "DATABASE", "PORTAL", "OTHER");

    private static final Map<String, Set<String>> MOVES = Map.of(
            "APPLIED", Set.of("SCREENING", "REJECTED", "WITHDRAWN"),
            "SCREENING", Set.of("SHORTLISTED", "REJECTED", "WITHDRAWN"),
            "SHORTLISTED", Set.of("SCREENING", "REJECTED", "WITHDRAWN"));

    private RecAgencyApplicationRules() {}

    /** @return the stage to move to, normalised, or throws */
    public static String checkMove(String from, String requested) {
        String to = requested == null ? "" : requested.trim().toUpperCase(java.util.Locale.ROOT);
        if (FINISHED.contains(from)) {
            throw new HandyFlowException("This application is " + from + " and cannot be moved", HttpStatus.CONFLICT, "APPLICATION_FINISHED");
        }
        if ("SUBMITTED".equals(to)) {
            throw new HandyFlowException("Use Submit to send a shortlisted candidate to the client", HttpStatus.BAD_REQUEST, "USE_SUBMIT");
        }
        if (!STAGES.contains(to)) {
            throw new HandyFlowException("Unknown stage: " + requested, HttpStatus.BAD_REQUEST, "INVALID_STAGE");
        }
        if (!MOVES.getOrDefault(from, Set.of()).contains(to)) {
            throw new HandyFlowException("An application cannot move from " + from + " to " + to, HttpStatus.CONFLICT, "INVALID_MOVE");
        }
        return to;
    }

    public static void checkReason(String to, String reason) {
        if ("REJECTED".equals(to) && (reason == null || reason.isBlank())) {
            throw new HandyFlowException("Say why the candidate is being rejected", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        }
    }

    public static void checkScore(Integer score) {
        if (score != null && (score < 1 || score > 5)) {
            throw new HandyFlowException("The score must be from 1 to 5", HttpStatus.BAD_REQUEST, "INVALID_SCORE");
        }
    }

    public static void checkSource(String source) {
        if (source != null && !SOURCES.contains(source)) {
            throw new HandyFlowException("Unknown source: " + source, HttpStatus.BAD_REQUEST, "INVALID_SOURCE");
        }
    }

    public static void checkCanScreen(String stage) {
        if (FINISHED.contains(stage)) {
            throw new HandyFlowException("This application is " + stage + " and can no longer be screened", HttpStatus.CONFLICT, "APPLICATION_FINISHED");
        }
    }

    public static void checkCanSubmit(String stage) {
        if (!"SHORTLISTED".equals(stage)) {
            throw new HandyFlowException("Only a shortlisted candidate can be submitted. This one is " + stage, HttpStatus.CONFLICT, "NOT_SHORTLISTED");
        }
    }
}
