package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.util.Map;

/** How each kind of escalation finds its yearly increase (PR-24). Pure, so it can be tested without a database. */
public final class EscalationRules {
    private EscalationRules() {}

    public static final String FIXED = "FIXED", CPI = "CPI", STEPPED = "STEPPED";

    /** Fixed: the same rate every year. */
    public static RentEngine.RateSource fixed(BigDecimal rate) {
        return (n, effective) -> rate == null || rate.signum() <= 0 ? BigDecimal.ZERO : rate;
    }

    /** Stepped: the rate set for that anniversary. An anniversary with no step is no increase (zero). */
    public static RentEngine.RateSource stepped(Map<Integer, BigDecimal> steps) {
        return (n, effective) -> steps.getOrDefault(n, BigDecimal.ZERO);
    }

    /**
     * CPI: the figure for the year the increase takes effect, plus the lease's margin, never more than the cap.
     * No figure for that year means "not known yet" (null), so the increase waits.
     */
    public static RentEngine.RateSource cpi(Map<Integer, BigDecimal> cpiByYear, BigDecimal margin, BigDecimal cap) {
        return (n, effective) -> {
            BigDecimal c = cpiByYear.get(effective.getYear());
            if (c == null) return null;
            BigDecimal r = c.add(margin == null ? BigDecimal.ZERO : margin);
            if (cap != null && r.compareTo(cap) > 0) r = cap;
            return r;
        };
    }

    /** What is wrong with a plan, in plain words, or null when it is fine. */
    public static String problem(String kind, Map<Integer, BigDecimal> steps, BigDecimal cap, BigDecimal margin) {
        if (kind == null || !(kind.equals(FIXED) || kind.equals(CPI) || kind.equals(STEPPED))) return "Choose fixed, CPI or stepped.";
        if (kind.equals(STEPPED)) {
            if (steps == null || steps.isEmpty()) return "Add at least one step.";
            for (var e : steps.entrySet()) {
                if (e.getKey() == null || e.getKey() < 1 || e.getKey() > 60) return "A step must be for anniversary 1 to 60.";
                if (e.getValue() == null || e.getValue().signum() < 0 || e.getValue().compareTo(BigDecimal.valueOf(100)) > 0) return "Each step must be between 0 and 100 percent.";
            }
        }
        if (kind.equals(CPI)) {
            if (margin != null && (margin.signum() < 0 || margin.compareTo(BigDecimal.valueOf(100)) > 0)) return "The extra percent on top of CPI must be between 0 and 100.";
            if (cap != null && (cap.signum() <= 0 || cap.compareTo(BigDecimal.valueOf(100)) > 0)) return "The cap must be more than 0 and not more than 100 percent.";
        }
        return null;
    }
}
