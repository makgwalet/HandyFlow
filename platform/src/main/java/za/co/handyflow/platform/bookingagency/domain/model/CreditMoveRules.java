package za.co.handyflow.platform.bookingagency.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Credit on a client's account, and using it against an invoice that is still owed. No database.
 * <p>
 * Credit on account is what an invoice holds when the client has paid (or been credited) more than it came to: a credit note on a paid
 * invoice. The ledger already has it (the credit note reversed the revenue against debtors), so using it moves nothing in the ledger:
 * it only reduces what the later invoice owes and clears the same amount from the invoice that held it.
 */
public final class CreditMoveRules {

    private CreditMoveRules() {}

    public record Source(UUID invoiceId, BigDecimal credit) {}
    public record Part(UUID invoiceId, BigDecimal amount) {}

    /** How much credit an invoice holds: what was paid and credited beyond its total (never negative). Void invoices hold none. */
    public static BigDecimal creditHeld(String status, BigDecimal balance) {
        if (InvoiceRules.VOID.equals(status) || balance == null || balance.signum() >= 0) return BigDecimal.ZERO;
        return balance.negate();
    }

    /** True when an invoice is still owed and can take credit. */
    public static boolean canTake(String status, BigDecimal balance) {
        boolean open = InvoiceRules.SENT.equals(status) || InvoiceRules.PARTIAL.equals(status) || InvoiceRules.OVERDUE.equals(status);
        return open && balance != null && balance.signum() > 0;
    }

    /** Why credit cannot be used on this invoice, or null. */
    public static String problem(String status, BigDecimal balance, BigDecimal available, BigDecimal amount) {
        if (InvoiceRules.VOID.equals(status)) return "INVOICE_VOID";
        if (!canTake(status, balance)) return "NOTHING_OWED";
        if (available == null || available.signum() <= 0) return "NO_CREDIT";
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2) return "AMOUNT_INVALID";
        if (amount.compareTo(balance) > 0) return "OVER_BALANCE";
        if (amount.compareTo(available) > 0) return "OVER_CREDIT";
        return null;
    }

    public static String message(String code, BigDecimal balance, BigDecimal available) {
        return switch (code) {
            case "INVOICE_VOID" -> "This invoice has been voided.";
            case "NOTHING_OWED" -> "Nothing is owed on this invoice, so there is nothing to use credit against.";
            case "NO_CREDIT" -> "This client has no credit on account.";
            case "AMOUNT_INVALID" -> "Enter an amount greater than zero, with at most two decimals.";
            case "OVER_BALANCE" -> "That is more than this invoice still owes, R " + (balance == null ? "" : balance.toPlainString()) + ".";
            case "OVER_CREDIT" -> "That is more than the credit on account, R " + (available == null ? "" : available.toPlainString()) + ".";
            default -> "That credit cannot be used.";
        };
    }

    /** Takes the amount from the invoices holding credit, in the order given (oldest first). Returns the parts, which add up to the amount. */
    public static List<Part> allocate(List<Source> sources, BigDecimal amount) {
        List<Part> out = new ArrayList<>();
        BigDecimal left = amount;
        for (Source s : sources) {
            if (left.signum() <= 0) break;
            if (s.credit() == null || s.credit().signum() <= 0) continue;
            BigDecimal take = left.min(s.credit());
            out.add(new Part(s.invoiceId(), take));
            left = left.subtract(take);
        }
        return out;
    }

    /** The status of an invoice after credit moved in or out: nothing owed means paid; otherwise overdue, part paid or as it was. */
    public static String statusAfterMove(String before, BigDecimal balanceAfter, BigDecimal paid, BigDecimal movedNet, java.time.LocalDate dueDate, java.time.LocalDate today) {
        if (balanceAfter.signum() <= 0) return InvoiceRules.PAID;
        if (dueDate.isBefore(today)) return InvoiceRules.OVERDUE;
        return (paid.signum() > 0 || movedNet.signum() > 0) ? InvoiceRules.PARTIAL : before;
    }
}
