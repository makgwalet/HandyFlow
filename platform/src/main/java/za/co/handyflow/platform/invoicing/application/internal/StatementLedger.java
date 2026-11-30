package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A customer's account as a dated list of what happened, with the balance after each line. Debits raise what the customer owes
 * (invoices, refunds paid out); credits lower it (payments, credit notes, write-offs, a voided invoice). Pure: the service gathers the
 * transactions, this decides the order, the opening balance and the running balance.
 */
public final class StatementLedger {

    private StatementLedger() {}

    /** Same-day order: an invoice comes before what settles it. */
    public enum Kind {
        INVOICE("Invoice"), VOID("Voided"), CREDIT_NOTE("Credit note"), WRITE_OFF("Written off"), PAYMENT("Payment"), REFUND("Refund");
        public final String label;
        Kind(String label) { this.label = label; }
    }

    public record Txn(LocalDate date, Kind kind, String ref, String description, BigDecimal debit, BigDecimal credit) {
        public Txn {
            debit = debit == null ? BigDecimal.ZERO : debit;
            credit = credit == null ? BigDecimal.ZERO : credit;
        }
    }

    public record Row(LocalDate date, Kind kind, String ref, String description, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}

    public record Result(BigDecimal opening, List<Row> rows, BigDecimal closing) {}

    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /**
     * Everything before {@code from} folds into the opening balance; everything after {@code to} is left out. Either bound may be null.
     */
    public static Result build(List<Txn> all, LocalDate from, LocalDate to) {
        List<Txn> sorted = new ArrayList<>(all == null ? List.<Txn>of() : all);
        sorted.removeIf(t -> t.date() == null || (to != null && t.date().isAfter(to)));
        sorted.sort(Comparator.comparing(Txn::date).thenComparing(t -> t.kind().ordinal()).thenComparing(t -> t.ref() == null ? "" : t.ref()));

        BigDecimal balance = BigDecimal.ZERO;
        BigDecimal opening = BigDecimal.ZERO;
        List<Row> rows = new ArrayList<>();
        for (Txn t : sorted) {
            balance = balance.add(t.debit()).subtract(t.credit());
            if (from != null && t.date().isBefore(from)) { opening = balance; continue; }
            rows.add(new Row(t.date(), t.kind(), t.ref(), t.description(), money(t.debit()), money(t.credit()), money(balance)));
        }
        return new Result(money(opening), List.copyOf(rows), money(balance));
    }

    /**
     * Whether the list agrees with the invoices: what the ledger says is owed should equal the invoices' open balances less any credit the
     * customer holds (unused payment credit and refunds waiting for approval). Within half a cent.
     */
    public static boolean reconciles(BigDecimal ledgerClosing, BigDecimal invoiceBalances, BigDecimal creditHeld) {
        BigDecimal expected = invoiceBalances.subtract(creditHeld);
        return ledgerClosing.subtract(expected).abs().compareTo(new BigDecimal("0.005")) < 0;
    }
}
