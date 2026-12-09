package za.co.handyflow.platform.collectionsagency.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Pure builder of a creditor client's trust statement for a period: opening balance, lines with a running balance, closing balance. */
public final class CollAgencyStatementRules {

    private CollAgencyStatementRules() {}

    public record Row(String id, LocalDate date, Instant createdAt, String type, BigDecimal amount, String reference,
                      String accountReference, String notes) {}

    /** signedAmount is plus for money received, minus for a reversal or a payment to the client. */
    public record Line(String id, LocalDate date, String type, String description, String reference, String accountReference,
                       BigDecimal signedAmount, BigDecimal balanceAfter) {}

    public record Statement(LocalDate from, LocalDate to, BigDecimal openingBalance, BigDecimal received, BigDecimal reversed,
                            BigDecimal paidToClient, BigDecimal closingBalance, List<Line> lines, BigDecimal refundedToDebtors) {}

    public static BigDecimal signed(String type, BigDecimal amount) {
        return "RECEIPT".equals(type) ? amount : amount.negate();
    }

    static String describe(String type) {
        return switch (type) {
            case "RECEIPT" -> "Payment received from debtor";
            case "REVERSAL" -> "Payment reversed";
            case "REMITTANCE" -> "Paid to you, after our commission";
            case "REFUND" -> "Refunded to a debtor who overpaid";
            default -> type;
        };
    }

    /** Why the period is not valid, or null. */
    public static String periodProblem(LocalDate from, LocalDate to) {
        if (from == null || to == null) return "Give the first and last day of the statement.";
        if (to.isBefore(from)) return "The last day cannot be before the first day.";
        if (from.plusYears(5).isBefore(to)) return "A statement can cover at most five years.";
        return null;
    }

    public static Statement build(List<Row> allRows, LocalDate from, LocalDate to) {
        List<Row> sorted = new ArrayList<>(allRows);
        sorted.sort(Comparator.comparing(Row::date).thenComparing(Row::createdAt));
        BigDecimal balance = BigDecimal.ZERO, received = BigDecimal.ZERO, reversed = BigDecimal.ZERO, paid = BigDecimal.ZERO, refunded = BigDecimal.ZERO;
        BigDecimal opening = null;
        List<Line> lines = new ArrayList<>();
        for (Row r : sorted) {
            if (r.date().isAfter(to)) break;
            if (r.date().isBefore(from)) {
                balance = balance.add(signed(r.type(), r.amount()));
                continue;
            }
            if (opening == null) opening = balance;
            BigDecimal s = signed(r.type(), r.amount());
            balance = balance.add(s);
            switch (r.type()) {
                case "RECEIPT" -> received = received.add(r.amount());
                case "REVERSAL" -> reversed = reversed.add(r.amount());
                case "REMITTANCE" -> paid = paid.add(r.amount());
                case "REFUND" -> refunded = refunded.add(r.amount());
                default -> { }
            }
            lines.add(new Line(r.id(), r.date(), r.type(), describe(r.type()), r.reference(), r.accountReference(), s, balance));
        }
        if (opening == null) opening = balance; // nothing in the period: opening and closing are the balance carried forward
        return new Statement(from, to, opening, received, reversed, paid, balance, lines, refunded);
    }
}
