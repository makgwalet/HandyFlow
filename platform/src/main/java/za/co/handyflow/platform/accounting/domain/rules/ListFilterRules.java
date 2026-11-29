package za.co.handyflow.platform.accounting.domain.rules;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Searching and paging the journal and bank-line lists (audit finding 1.9). The queries never see a null filter (a null
 * bound parameter is a data-type problem on PostgreSQL), so each filter that is not given becomes a value that matches
 * everything. Pure.
 */
public final class ListFilterRules {

    public static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    public static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);
    /** Matches no account: only ever paired with {@code anyAccount = true}. */
    public static final UUID NO_ACCOUNT = new UUID(0L, 0L);
    /** The LIKE escape character the queries declare ({@code ESCAPE '!'}). */
    public static final char ESCAPE = '!';

    public static final int DEFAULT_PAGE_SIZE = 25;
    public static final int MAX_PAGE_SIZE = 200;

    private static final Set<String> JOURNAL_STATUSES = Set.of("DRAFT", "POSTED", "REVERSED");

    private ListFilterRules() {}

    public static LocalDate fromOrMin(LocalDate from) { return from != null ? from : MIN_DATE; }

    public static LocalDate toOrMax(LocalDate to) { return to != null ? to : MAX_DATE; }

    /** Null when the dates are usable. */
    public static String dateProblem(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) return "The 'from' date is after the 'to' date";
        return null;
    }

    /** A lower-case {@code %text%} pattern for LIKE with {@link #ESCAPE}; anything typed is matched literally. Blank matches everything. */
    public static String likePattern(String q) {
        if (q == null || q.isBlank()) return "%";
        StringBuilder sb = new StringBuilder("%");
        for (char c : q.trim().toLowerCase(Locale.ROOT).toCharArray()) {
            if (c == ESCAPE || c == '%' || c == '_') sb.append(ESCAPE);
            sb.append(c);
        }
        return sb.append('%').toString();
    }

    /** DRAFT, POSTED or REVERSED upper-cased; null for "all". */
    public static String journalStatus(String status) {
        if (status == null || status.isBlank() || status.equalsIgnoreCase("ALL")) return null;
        String s = status.trim().toUpperCase(Locale.ROOT);
        if (!JOURNAL_STATUSES.contains(s)) throw new IllegalArgumentException("Status must be DRAFT, POSTED or REVERSED");
        return s;
    }

    /** Which bank lines to show: null for all, TRUE for matched ones, FALSE for the rest. */
    public static Boolean reconciledFilter(String value) {
        if (value == null || value.isBlank() || value.equalsIgnoreCase("ALL")) return null;
        if (value.equalsIgnoreCase("RECONCILED")) return Boolean.TRUE;
        if (value.equalsIgnoreCase("UNRECONCILED")) return Boolean.FALSE;
        throw new IllegalArgumentException("Reconciled must be ALL, RECONCILED or UNRECONCILED");
    }

    public static int pageSize(int requested) {
        if (requested <= 0) return DEFAULT_PAGE_SIZE;
        return Math.min(requested, MAX_PAGE_SIZE);
    }

    public static int pageIndex(int requested) { return Math.max(requested, 0); }
}
