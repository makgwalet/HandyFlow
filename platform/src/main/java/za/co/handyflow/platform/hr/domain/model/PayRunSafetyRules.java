package za.co.handyflow.platform.hr.domain.model;

import java.util.List;

/** Checks that stop a pay run being made or calculated in a way that would pay people wrongly. */
public final class PayRunSafetyRules {

    private PayRunSafetyRules() {}

    public static final String MONTHLY = "MONTHLY";
    /** How many names a refusal lists before it says "and N more". */
    public static final int NAMES_SHOWN = 10;

    /** Only monthly pay is worked out correctly until pay groups exist. A blank or unknown frequency is not monthly. */
    public static boolean isMonthly(String payFrequency) { return MONTHLY.equals(payFrequency); }

    /** The refusal when another run already covers part of the period, or null when it is free. */
    public static String overlapProblem(long overlappingRuns) {
        return overlappingRuns > 0
                ? "Another pay run already covers part of this period. Cancel it first, or choose a period that does not overlap it."
                : null;
    }

    /** The refusal when employees on the run are not paid monthly, naming them; null when there are none. */
    public static String nonMonthlyProblem(List<String> names) {
        if (names == null || names.isEmpty()) return null;
        String shown = String.join(", ", names.subList(0, Math.min(NAMES_SHOWN, names.size())));
        String more = names.size() > NAMES_SHOWN ? " and " + (names.size() - NAMES_SHOWN) + " more" : "";
        return "This run cannot be calculated: " + names.size() + (names.size() == 1 ? " employee is" : " employees are")
                + " not paid monthly (" + shown + more + "). Weekly and fortnightly pay is not supported yet, because it would be worked out "
                + "as a month and taxed wrongly. Change them to monthly pay to include them in a run.";
    }
}
