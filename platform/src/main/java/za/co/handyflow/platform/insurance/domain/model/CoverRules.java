package za.co.handyflow.platform.insurance.domain.model;

import java.time.LocalDate;
import java.util.List;

/** Pure rules: is an asset covered today, given the policy terms that list it? */
public final class CoverRules {
    private CoverRules() {}

    public enum State { COVERED, LAPSED, STARTS_LATER, NONE }

    /** One policy term that lists the asset. */
    public record Term(String status, LocalDate start, LocalDate end) {}

    /**
     * COVERED: an ACTIVE term that has started and not ended (its last day still counts).
     * LAPSED: only a LAPSED term is running: the policy exists but is not paid up.
     * STARTS_LATER: nothing in force, but a term is lined up to start.
     * NONE: no usable term.
     */
    public static State stateFor(List<Term> terms, LocalDate today) {
        boolean lapsed = false, later = false;
        for (Term t : terms) {
            boolean running = !t.start().isAfter(today) && !t.end().isBefore(today);
            switch (t.status()) {
                case "ACTIVE" -> { if (running) return State.COVERED; if (t.start().isAfter(today)) later = true; }
                case "LAPSED" -> { if (running) lapsed = true; }
                case "SCHEDULED" -> { if (t.start().isAfter(today)) later = true; }
                default -> { }
            }
        }
        return lapsed ? State.LAPSED : later ? State.STARTS_LATER : State.NONE;
    }

    /** When the cover in force today ends, following renewals that start the day the last term ends. Null when nothing is in force. */
    public static LocalDate coveredUntil(List<Term> terms, LocalDate today) {
        LocalDate best = null;
        for (Term t : terms) {
            if (!"ACTIVE".equals(t.status()) || t.start().isAfter(today) || t.end().isBefore(today)) continue;
            if (best == null || t.end().isAfter(best)) best = t.end();
        }
        if (best == null) return null;
        boolean moved = true;
        while (moved) {
            moved = false;
            for (Term t : terms) {
                if (("ACTIVE".equals(t.status()) || "SCHEDULED".equals(t.status())) && !t.start().isAfter(best.plusDays(1)) && t.end().isAfter(best)) { best = t.end(); moved = true; }
            }
        }
        return best;
    }
}
