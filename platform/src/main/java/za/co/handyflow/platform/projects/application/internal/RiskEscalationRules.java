package za.co.handyflow.platform.projects.application.internal;

/**
 * When the daily risk escalation email is due. A risk is announced when its rating is AMBER or RED and worse than the rating last announced
 * (none counts as GREEN). When the rating falls, the remembered rating falls with it, so a later rise is announced again.
 * The SQL in ProjectRiskRepository must rank ratings the same way.
 */
public final class RiskEscalationRules {

    private RiskEscalationRules() {}

    public static int rank(String rating) {
        if ("RED".equals(rating)) return 3;
        if ("AMBER".equals(rating)) return 2;
        return 1;
    }

    public static boolean shouldNotify(String rating, String notified) {
        return rank(rating) >= 2 && rank(rating) > rank(notified);
    }

    /** What to remember after a check: a lower rating replaces the remembered one; otherwise it is only set when announced. */
    public static String remembered(String rating, String notified) {
        if (shouldNotify(rating, notified)) return rating;
        return rank(rating) < rank(notified) ? rating : notified;
    }
}
