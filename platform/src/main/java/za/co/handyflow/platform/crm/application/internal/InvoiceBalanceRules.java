package za.co.handyflow.platform.crm.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Set;

/**
 * Which invoices count against a customer. Pure, no database. The SQL in
 * {@code CustomerRepository.countUnpaidInvoices} and in the {@code customer_360_summary} view
 * (V1016) spells the same lists out; {@code Crm360WiringTest} keeps the three in step.
 *
 * Invoices are DRAFT, ISSUED, PARTIALLY_PAID, PAID, OVERPAID, OVERDUE, WRITTEN_OFF and CANCELLED.
 * There is no SENT status.
 */
public final class InvoiceBalanceRules {
    /** Issued and still owing something. */
    public static final Set<String> OPEN = Set.of("ISSUED", "PARTIALLY_PAID", "OVERDUE");
    /** Not yet issued, or thrown away: these never count towards what a customer was billed. */
    public static final Set<String> NOT_BILLED = Set.of("DRAFT", "CANCELLED");

    private InvoiceBalanceRules() {}

    private static BigDecimal money(BigDecimal v) { return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP); }

    /** What an invoice still owes: total less paid, credited and written off; never below zero. Same sum as invoicing. */
    public static BigDecimal balanceDue(BigDecimal total, BigDecimal paid, BigDecimal credited, BigDecimal writtenOff) {
        return money(money(total).subtract(money(paid)).subtract(money(credited)).subtract(money(writtenOff)).max(BigDecimal.ZERO));
    }

    /** An issued invoice with something left to pay. */
    public static boolean isOpen(String status, BigDecimal balance) {
        return status != null && OPEN.contains(status) && money(balance).signum() > 0;
    }

    /** Whether the invoice stops its customer being deleted or turned back into a lead. A draft counts: it would be left pointing at nobody. */
    public static boolean blocksDelete(String status, BigDecimal balance) {
        return "DRAFT".equals(status) || isOpen(status, balance);
    }

    /** Whether the invoice is part of what the customer has been billed. */
    public static boolean isBilled(String status) {
        return status != null && !NOT_BILLED.contains(status);
    }
}
