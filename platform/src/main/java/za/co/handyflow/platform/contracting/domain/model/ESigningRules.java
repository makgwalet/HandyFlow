package za.co.handyflow.platform.contracting.domain.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * Agreements the Electronic Communications and Transactions Act (Schedule 2) keeps out of electronic signing: the sale of land, leases of
 * land or buildings for more than twenty years, wills and bills of exchange. A contract that looks like one of these cannot be sent for
 * electronic signature. This is a safety net on the contract type, the title and the dates, not legal advice: the wording must be
 * confirmed by an attorney, and anything it cannot recognise is the sender's responsibility.
 * <p>
 * The same rule is in handyflow-web (esigningRules.ts) so the wizard can warn early.
 */
public final class ESigningRules {
    private ESigningRules() {}

    public static final int LONG_LEASE_YEARS = 20;

    private static final List<String> TITLE_PHRASES = List.of(
            "last will", "will and testament", "bill of exchange", "bills of exchange",
            "sale of land", "sale of immovable", "sale of fixed property", "alienation of land", "deed of sale of land");

    /** Why this contract cannot be signed electronically, or null when nothing in it says so. Null-safe. */
    public static String problem(String contractType, String title, LocalDate startDate, LocalDate endDate) {
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT);
        for (String phrase : TITLE_PHRASES)
            if (t.contains(phrase))
                return "This looks like an agreement that the law does not allow to be signed electronically (a sale of land, a will or a bill of exchange). "
                        + "It must be signed on paper, or with an advanced electronic signature where the law allows one. If the title is wrong, change it.";
        if ("LEASE".equalsIgnoreCase(contractType == null ? "" : contractType.trim()) && startDate != null && endDate != null
                && endDate.isAfter(startDate.plusYears(LONG_LEASE_YEARS)))
            return "A lease of land or buildings for more than " + LONG_LEASE_YEARS + " years cannot be signed electronically. "
                    + "It must be signed on paper. If this lease is not for land or buildings, use another contract type; if the dates are wrong, correct them.";
        return null;
    }
}
