package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Compares what the ledger says customers owe (account 1100) with what the open invoices say (audit section 6: nothing
 * showed when the two drift apart). Pure.
 */
public final class SubLedgerRules {

    private SubLedgerRules() {}

    public record Result(BigDecimal ledger, BigDecimal invoices, BigDecimal difference, boolean matches, List<String> hints) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * {@code difference} is ledger minus invoices. It matches when equal to the cent. The hints name the likeliest causes:
     * postings that failed or are still drafts, and what a higher or lower ledger usually means.
     */
    public static Result compare(BigDecimal ledger, BigDecimal invoices, long openPostingProblems, long draftJournals) {
        BigDecimal l = nz(ledger), i = nz(invoices);
        BigDecimal diff = l.subtract(i);
        boolean matches = diff.compareTo(BigDecimal.ZERO) == 0;
        List<String> hints = new ArrayList<>();
        if (!matches) {
            if (openPostingProblems > 0)
                hints.add(openPostingProblems + " posting" + (openPostingProblems == 1 ? " has" : "s have") + " failed and " + (openPostingProblems == 1 ? "is" : "are") + " not in the ledger. Fix them under Posting problems");
            if (draftJournals > 0)
                hints.add(draftJournals + " draft journal" + (draftJournals == 1 ? " is" : "s are") + " not posted yet");
            if (diff.signum() > 0)
                hints.add("The ledger is higher than the invoices: a receipt or credit note may be recorded on the invoice but not posted to the ledger, or a manual journal was posted to Accounts Receivable");
            else
                hints.add("The ledger is lower than the invoices: an invoice may not have been posted to the ledger, or a manual journal reduced Accounts Receivable");
        }
        return new Result(l, i, diff, matches, List.copyOf(hints));
    }

    /** Most unposted invoices listed; the count and total still cover all of them. */
    public static final int MAX_LISTED = 50;

    /** The note shown with the list: how many, how much, and where to fix them. Null when there are none. */
    public static String unpostedNote(long count, BigDecimal total, long queued) {
        if (count <= 0) return null;
        String base = count + " issued invoice" + (count == 1 ? " has" : "s have") + " no journal in the ledger (R " + nz(total).toPlainString() + ")";
        if (queued >= count) return base + ". All are in Posting problems: retry them there";
        if (queued > 0) return base + ". " + queued + " of them " + (queued == 1 ? "is" : "are") + " in Posting problems; the rest were never posted";
        return base + ". None is in Posting problems, so nothing will post them until you do";
    }
}
