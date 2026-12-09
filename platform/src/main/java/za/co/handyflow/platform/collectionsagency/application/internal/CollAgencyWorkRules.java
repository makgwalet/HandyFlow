package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Decides which agency accounts need a person's attention today and why. One line per account, showing its most
 * pressing reason first. Pure: no database, no clock. Nothing is stored, so there is nothing to keep in step.
 */
public final class CollAgencyWorkRules {

    private CollAgencyWorkRules() {}

    public static final Set<String> TERMINAL = Set.of("RECOVERED", "RETURNED_TO_CLIENT", "WRITTEN_OFF", "CLOSED");
    static final int NEVER_CONTACTED_AFTER_DAYS = 3;
    static final int PROMISE_DUE_WITHIN_DAYS = 2;

    /** Reasons, most pressing first. */
    public enum Reason { DISPUTE_OPEN, PROMISE_BROKEN, PROMISE_DUE, NEVER_CONTACTED, NO_RECENT_CONTACT }

    public record Account(UUID id, UUID clientId, String debtorName, String accountReference, BigDecimal balance, String status, LocalDate placedDate,
                          LocalDate lastContactDate, LocalDate promiseContactDate, LocalDate promisedDate, BigDecimal promisedAmount,
                          LocalDate lastReceiptDate, LocalDate disputeRaisedDate, UUID collectorId) {}

    public record Item(UUID accountId, UUID clientId, String debtorName, String accountReference, BigDecimal balance, Reason reason, String detail,
                       List<Reason> otherReasons, UUID collectorId) {}

    public static List<Item> build(List<Account> accounts, LocalDate today, int staleDays) {
        int stale = Math.max(1, staleDays);
        List<Item> out = new ArrayList<>();
        for (Account a : accounts) {
            if (a.balance() == null || a.balance().signum() <= 0 || TERMINAL.contains(a.status())) continue;
            List<Reason> reasons = new ArrayList<>();
            String firstDetail = null;
            if (a.disputeRaisedDate() != null) {
                // An account in dispute is on hold, so contact reminders would be wrong. The dispute is the only task.
                out.add(new Item(a.id(), a.clientId(), a.debtorName(), a.accountReference(), a.balance(), Reason.DISPUTE_OPEN,
                        "Dispute open since " + a.disputeRaisedDate() + ". It needs a decision.", List.of(), a.collectorId()));
                continue;
            }
            boolean paidSincePromise = a.lastReceiptDate() != null && a.promiseContactDate() != null && !a.lastReceiptDate().isBefore(a.promiseContactDate());
            if (a.promisedDate() != null && !paidSincePromise) {
                String amt = a.promisedAmount() == null ? "" : " R" + a.promisedAmount().toPlainString();
                if (a.promisedDate().isBefore(today)) {
                    reasons.add(Reason.PROMISE_BROKEN);
                    firstDetail = "Promised" + amt + " by " + a.promisedDate() + " (" + ChronoUnit.DAYS.between(a.promisedDate(), today) + " day(s) ago). Nothing received since.";
                } else if (ChronoUnit.DAYS.between(today, a.promisedDate()) <= PROMISE_DUE_WITHIN_DAYS) {
                    reasons.add(Reason.PROMISE_DUE);
                    firstDetail = "Promised" + amt + " by " + a.promisedDate() + ".";
                }
            }
            if (a.lastContactDate() == null) {
                if (a.placedDate() != null && ChronoUnit.DAYS.between(a.placedDate(), today) >= NEVER_CONTACTED_AFTER_DAYS) {
                    reasons.add(Reason.NEVER_CONTACTED);
                    if (firstDetail == null) firstDetail = "Placed " + ChronoUnit.DAYS.between(a.placedDate(), today) + " days ago and never contacted.";
                }
            } else if (ChronoUnit.DAYS.between(a.lastContactDate(), today) >= stale) {
                reasons.add(Reason.NO_RECENT_CONTACT);
                if (firstDetail == null) firstDetail = "Last contact " + ChronoUnit.DAYS.between(a.lastContactDate(), today) + " days ago.";
            }
            if (reasons.isEmpty()) continue;
            reasons.sort(Comparator.naturalOrder());
            out.add(new Item(a.id(), a.clientId(), a.debtorName(), a.accountReference(), a.balance(), reasons.get(0), firstDetail, reasons.subList(1, reasons.size()), a.collectorId()));
        }
        out.sort(Comparator.comparing(Item::reason).thenComparing(Item::balance, Comparator.reverseOrder()).thenComparing(Item::debtorName, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }
}
