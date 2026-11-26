package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.util.*;

/**
 * Keeps run-review findings as exceptions a person can work through.
 * Findings from the two stages of a run's life are kept apart: PREFLIGHT while the run is a draft, VARIANCE once it is calculated.
 * A finding that is no longer reported is CLEARED (fixed); one that comes back is OPEN again. Blocking findings can only be fixed, never explained.
 */
public final class ExceptionRules {
    private ExceptionRules() {}

    public static final String OPEN = "OPEN";
    public static final String EXPLAINED = "EXPLAINED";
    public static final String CLEARED = "CLEARED";
    public static final String PREFLIGHT = "PREFLIGHT";
    public static final String VARIANCE = "VARIANCE";

    public static final int MIN_NOTE = 5;
    public static final int MAX_NOTE = 1000;
    private static final UUID NIL = new UUID(0L, 0L);

    /** Identifies a finding within a run. */
    public static String key(String code, UUID employeeId) { return code + "|" + (employeeId == null ? NIL : employeeId); }

    public static UUID employeeKey(UUID employeeId) { return employeeId == null ? NIL : employeeId; }

    /** Which stage of a run's life a finding belongs to. */
    public static String stageOf(String code) {
        return switch (code) {
            case "NET_PAY_CHANGED", "NEW_IN_RUN", "NOT_IN_THIS_RUN" -> VARIANCE;
            default -> PREFLIGHT;
        };
    }

    /** The stage whose findings are current for a run in this status. */
    public static String currentStage(String runStatus) { return "DRAFT".equals(runStatus) ? PREFLIGHT : VARIANCE; }

    /** What to do with the stored exceptions of one stage, given the findings reported now. Keys are {@link #key}. */
    public record Plan(List<RunReviewRules.Finding> insert, List<RunReviewRules.Finding> refresh, List<String> clear, List<String> reopen) {}

    /** {@code stored} maps key to status for the stage being checked. */
    public static Plan plan(Map<String, String> stored, List<RunReviewRules.Finding> current) {
        List<RunReviewRules.Finding> insert = new ArrayList<>(), refresh = new ArrayList<>();
        List<String> reopen = new ArrayList<>(), clear = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (RunReviewRules.Finding f : current) {
            String k = key(f.code(), f.employeeId());
            if (!seen.add(k)) continue;
            String status = stored.get(k);
            if (status == null) insert.add(f);
            else {
                refresh.add(f);
                if (CLEARED.equals(status)) reopen.add(k);
            }
        }
        for (Map.Entry<String, String> e : stored.entrySet()) {
            if (!seen.contains(e.getKey()) && !CLEARED.equals(e.getValue())) clear.add(e.getKey());
        }
        return new Plan(insert, refresh, clear, reopen);
    }

    /** Why a finding cannot be explained, or null if it can. */
    public static String explainProblem(String severity, String status, String note) {
        if (RunReviewRules.BLOCK.equals(severity)) return "A blocking problem cannot be explained. Fix it so the run can go ahead.";
        if (CLEARED.equals(status)) return "This has already been fixed.";
        String n = note == null ? "" : note.trim();
        if (n.length() < MIN_NOTE) return "Say why this is fine, in a few words, so the reviewer can see the reason.";
        if (n.length() > MAX_NOTE) return "Keep the reason under " + MAX_NOTE + " characters.";
        return null;
    }

    /** Why an explanation cannot be withdrawn, or null. */
    public static String reopenProblem(String status) {
        return EXPLAINED.equals(status) ? null : "Only an explained exception can be reopened.";
    }

    /** Most pressing first: blocking, then open, then explained; within those, soonest pay date. */
    public static int compare(String sevA, String statusA, java.time.LocalDate payA, String sevB, String statusB, java.time.LocalDate payB) {
        int c = Integer.compare(rank(sevA, statusA), rank(sevB, statusB));
        if (c != 0) return c;
        if (payA == null || payB == null) return 0;
        return payA.compareTo(payB);
    }

    private static int rank(String severity, String status) {
        if (RunReviewRules.BLOCK.equals(severity)) return 0;
        return OPEN.equals(status) ? 1 : 2;
    }
}
