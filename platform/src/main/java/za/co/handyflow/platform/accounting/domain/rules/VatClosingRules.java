package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * When a VAT period may be closed or reopened, and what a closed period locks (audit section 2: closing a VAT period did
 * not require an attached VAT201, did not lock the ledger for the period, and the screen gave no confirmation).
 *
 * <p>Closing is the step before the return goes to SARS, so it is refused until the period has ended, the VAT201 has been
 * attached and still agrees with the ledger, nothing dated in the period is waiting to be posted, and the return itself
 * has no problems. A closed period then takes no journals dated inside it until an administrator reopens it with a
 * reason; a correction goes into the open period instead.</p>
 *
 * <p>Pure: no database, no clock.</p>
 */
public final class VatClosingRules {

    public static final int MIN_REOPEN_REASON = 10;
    public static final int MAX_REOPEN_REASON = 500;

    private VatClosingRules() {}

    /** What is known about the period when someone asks to close it. */
    public record Facts(String status, LocalDate periodStart, LocalDate periodEnd, LocalDate today, boolean attached,
                        BigDecimal attachedOutput, BigDecimal attachedInput, BigDecimal ledgerOutput, BigDecimal ledgerInput,
                        long draftJournals, List<String> returnProblems) {}

    /** Everything that stops the period being closed, in the order to deal with it. Empty when it can be closed. */
    public static List<String> closeProblems(Facts f) {
        List<String> out = new ArrayList<>();
        if (!"OPEN".equals(f.status())) {
            out.add("This VAT period is not open");
            return out;
        }
        if (!f.today().isAfter(f.periodEnd()))
            out.add("The period runs to " + f.periodEnd() + ". It can be closed from " + f.periodEnd().plusDays(1));
        if (f.returnProblems() != null) out.addAll(f.returnProblems());
        if (!f.attached()) {
            out.add("Calculate the VAT201 and attach it to the period first");
        } else if (differs(f.attachedOutput(), f.ledgerOutput()) || differs(f.attachedInput(), f.ledgerInput())) {
            out.add("The ledger has changed since the VAT201 was attached (attached: output R" + plain(f.attachedOutput())
                    + ", input R" + plain(f.attachedInput()) + "; now: output R" + plain(f.ledgerOutput()) + ", input R"
                    + plain(f.ledgerInput()) + "). Attach it again and review the return");
        }
        if (f.draftJournals() > 0)
            out.add(f.draftJournals() + (f.draftJournals() == 1 ? " journal dated in this period is" : " journals dated in this period are")
                    + " still a draft. Post or discard " + (f.draftJournals() == 1 ? "it" : "them") + " first");
        return out;
    }

    /** The first thing in the way, or null. */
    public static String closeProblem(Facts f) {
        List<String> all = closeProblems(f);
        return all.isEmpty() ? null : all.get(0);
    }

    /**
     * Why a period cannot be reopened, or null. {@code otherOpenPeriod} describes another open period, or is null: only
     * one VAT period is open at a time.
     */
    public static String reopenProblem(String status, String reason, String otherOpenPeriod) {
        if ("SUBMITTED".equals(status)) return "A submitted VAT period cannot be reopened";
        if (!"CLOSED".equals(status)) return "Only a closed VAT period can be reopened";
        if (otherOpenPeriod != null) return "Another VAT period is open (" + otherOpenPeriod + "). Close it first";
        if (reason == null || reason.trim().length() < MIN_REOPEN_REASON)
            return "Say why the VAT period is being reopened (at least " + MIN_REOPEN_REASON + " characters)";
        if (reason.trim().length() > MAX_REOPEN_REASON) return "Keep the reason to " + MAX_REOPEN_REASON + " characters";
        return null;
    }

    /**
     * The reason a journal dated {@code entryDate} cannot be made, or null. {@code closedStart} and {@code closedEnd} are
     * the dates of the closed VAT period that holds the date, or null when none does.
     */
    public static String postProblem(LocalDate entryDate, LocalDate closedStart, LocalDate closedEnd) {
        if (entryDate == null || closedStart == null || closedEnd == null) return null;
        if (entryDate.isBefore(closedStart) || entryDate.isAfter(closedEnd)) return null;
        return "The VAT period " + closedStart + " to " + closedEnd + " is closed, so nothing can be dated " + entryDate
                + ". Date the entry in the open period, or ask an administrator to reopen the VAT period";
    }

    private static boolean differs(BigDecimal a, BigDecimal b) {
        return (a == null ? BigDecimal.ZERO : a).compareTo(b == null ? BigDecimal.ZERO : b) != 0;
    }

    private static String plain(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).toPlainString(); }
}
