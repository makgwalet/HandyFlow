package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.Locale;
import java.util.Set;

/**
 * Which stage moves a placement may make. Pure rules, no database, so they can be tested alone.
 * <p>
 * Before this class the advance-stage call accepted any text as the new stage, so a caller could jump straight to PLACED with no
 * salary and no fee, or park a placement in a stage nothing ever handles. Now:
 * <ul>
 *   <li>the screen's own pipeline moves are allowed, forwards or back (real pipelines do move back);</li>
 *   <li>PLACED is reachable only through mark-placed, which computes and stores the fee;</li>
 *   <li>COMPLETED and FAILED_GUARANTEE are reached only by the guarantee sweep and the fail-guarantee action;</li>
 *   <li>a placed or finished placement cannot be moved by hand at all.</li>
 * </ul>
 */
public final class RecAgencyPlacementRules {

    /** Stages a person may move a live placement into by hand. */
    public static final Set<String> ADVANCE_TARGETS = Set.of(
            "SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED",
            "REJECTED_BY_CLIENT", "WITHDRAWN", "CANDIDATE_DECLINED");

    /** Stages from which mark-placed is allowed: the placement is still in the pipeline. */
    public static final Set<String> OPEN_STAGES = Set.of("SUBMITTED", "CLIENT_REVIEW", "CLIENT_INTERVIEW", "OFFERED");

    public static final Set<String> TERMINAL_STAGES = Set.of(
            "REJECTED_BY_CLIENT", "WITHDRAWN", "CANDIDATE_DECLINED", "FAILED_GUARANTEE", "COMPLETED");

    private RecAgencyPlacementRules() {}

    public static String normalise(String stage) {
        return stage == null ? "" : stage.trim().toUpperCase(Locale.ROOT);
    }

    /** Throws a clear 4xx if a hand move from {@code from} to {@code to} is not allowed; returns the cleaned target stage. */
    public static String checkAdvance(String from, String to) {
        String target = normalise(to);
        if (TERMINAL_STAGES.contains(from)) {
            throw conflict("A " + from + " placement cannot be moved", "PLACEMENT_FINISHED");
        }
        if ("PLACED".equals(from)) {
            throw conflict("A placed candidate stays placed until the guarantee period ends or a guarantee failure is recorded",
                    "PLACEMENT_ALREADY_PLACED");
        }
        if ("PLACED".equals(target)) {
            throw new HandyFlowException("Use Mark placed to place a candidate: it records the salary and the fee",
                    HttpStatus.BAD_REQUEST, "USE_MARK_PLACED");
        }
        if (!ADVANCE_TARGETS.contains(target)) {
            throw new HandyFlowException("'" + to + "' is not a stage a placement can be moved to by hand",
                    HttpStatus.BAD_REQUEST, "INVALID_STAGE");
        }
        return target;
    }

    /** Throws a clear 409 unless the placement is still live and not yet placed. */
    public static void checkMarkPlaced(String stage) {
        if ("PLACED".equals(stage)) {
            throw conflict("This candidate is already placed", "ALREADY_PLACED");
        }
        if (!OPEN_STAGES.contains(stage)) {
            throw conflict("A " + stage + " placement cannot be placed", "PLACEMENT_FINISHED");
        }
    }

    /** Throws a clear 409 unless the placement is PLACED (the only stage a guarantee can fail from). */
    public static void checkFailGuarantee(String stage) {
        if (!"PLACED".equals(stage)) {
            throw conflict("Only a placed candidate can fail the guarantee: this placement is " + stage, "NOT_PLACED");
        }
    }

    private static HandyFlowException conflict(String message, String code) {
        return new HandyFlowException(message, HttpStatus.CONFLICT, code);
    }
}
