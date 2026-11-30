package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Who gets a month-end statement and what the email says (chunk 95). Pure rules. */
public final class StatementBatchRules {

    public static final int MAX_PER_RUN = 500;

    public static final String SEND = "SEND";
    public static final String NO_EMAIL = "NO_EMAIL";
    public static final String OPTED_OUT = "OPTED_OUT";
    public static final String ALREADY_SENT = "ALREADY_SENT";
    public static final String NOT_PICKED = "NOT_PICKED";

    private StatementBatchRules() {}

    public record Candidate(java.util.UUID customerId, String name, String email, BigDecimal balance, boolean optedOut, boolean alreadySent) {}

    /** The last day of the month before today's: the usual period to send in the first days of a month. */
    public static LocalDate defaultPeriodEnd(LocalDate today) {
        return today.withDayOfMonth(1).minusDays(1);
    }

    /** Null when the date can be used: a month end that is not in the future and not more than two years back. */
    public static String periodProblem(LocalDate periodTo, LocalDate today) {
        if (periodTo == null) return "Choose the statement date.";
        if (periodTo.isAfter(today)) return "The statement date cannot be in the future.";
        if (periodTo.isBefore(today.minusYears(2))) return "The statement date cannot be more than two years back.";
        return null;
    }

    private static boolean usable(String email) {
        if (email == null) return false;
        String e = email.trim();
        int at = e.indexOf('@');
        return at > 0 && at < e.length() - 3 && e.indexOf('.', at) > at + 1 && e.indexOf(' ') < 0;
    }

    /** SEND, or why not. A customer with nothing owing never appears as a candidate. */
    public static String decide(Candidate c, java.util.Set<java.util.UUID> picked) {
        if (picked != null && !picked.isEmpty() && !picked.contains(c.customerId())) return NOT_PICKED;
        if (!usable(c.email())) return NO_EMAIL;
        if (c.optedOut()) return OPTED_OUT;
        if (c.alreadySent()) return ALREADY_SENT;
        return SEND;
    }

    public static String subject(String company, LocalDate periodTo) {
        return "Statement of account from " + company + " as at " + periodTo;
    }

    /** Counts per decision, in a fixed order, for the summary shown to the person. */
    public static java.util.Map<String, Integer> tally(List<String> decisions) {
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (String k : List.of(SEND, NO_EMAIL, OPTED_OUT, ALREADY_SENT, NOT_PICKED)) m.put(k, 0);
        for (String d : decisions) m.merge(d, 1, Integer::sum);
        return m;
    }
}
