package za.co.handyflow.platform.accountant.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure checks for tax invoices and credit notes. The list of required details is the practice's reading of the VAT
 * Act's tax invoice requirements and must be confirmed by the tax practitioner who approves the VAT_INVOICE rule set.
 * Nothing here switches tax invoices on: that needs {@link #gateProblems}.
 */
public final class TaxInvoiceRules {
    private TaxInvoiceRules() {}

    public record Party(String name, String address, String vatNumber) {}
    public record Line(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate, BigDecimal amount) {}

    private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

    /** A South African VAT number is ten digits and starts with 4. */
    public static boolean vatNumberValid(String v) {
        return v != null && v.trim().matches("4\\d{9}");
    }

    /** Why tax invoices cannot be switched on or used yet. Empty means they may be. */
    public static List<String> gateProblems(boolean vatRegistered, boolean enabled, String supplierVatNumber, boolean ruleSetApproved) {
        List<String> p = new ArrayList<>();
        if (!vatRegistered) p.add("The practice has not confirmed that it is registered for VAT.");
        if (!vatNumberValid(supplierVatNumber)) p.add("The practice profile has no valid VAT number (ten digits, starting with 4).");
        if (!ruleSetApproved) p.add("No VAT invoice rule set has been approved by a named tax practitioner.");
        if (!enabled) p.add("Tax invoices have not been switched on.");
        return p;
    }

    public static List<String> invoiceProblems(Party supplier, Party recipient, LocalDate issueDate, LocalDate today, List<Line> lines,
                                               BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        List<String> p = new ArrayList<>();
        if (blank(supplier.name())) p.add("The supplier's name is missing.");
        if (blank(supplier.address())) p.add("The supplier's address is missing. Add it to the practice profile.");
        if (!vatNumberValid(supplier.vatNumber())) p.add("The supplier's VAT number is missing or not valid.");
        if (blank(recipient.name())) p.add("The client's name is missing.");
        if (blank(recipient.address())) p.add("The client's address is missing. A tax invoice must show it.");
        if (!blank(recipient.vatNumber()) && !vatNumberValid(recipient.vatNumber())) p.add("The client's VAT number is not valid (ten digits, starting with 4).");
        if (issueDate == null || issueDate.isAfter(today)) p.add("The invoice date cannot be missing or in the future.");
        if (lines == null || lines.isEmpty()) { p.add("The fee note has no lines."); return p; }
        BigDecimal sum = BigDecimal.ZERO, vatSum = BigDecimal.ZERO;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            if (blank(l.description())) p.add("Line " + (i + 1) + " has no description.");
            if (l.quantity() == null || l.quantity().signum() <= 0) p.add("Line " + (i + 1) + " has no quantity.");
            if (l.amount() == null || l.vatRate() == null) { p.add("Line " + (i + 1) + " is missing its amount or VAT rate."); continue; }
            sum = sum.add(l.amount());
            vatSum = vatSum.add(l.amount().multiply(l.vatRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
        }
        if (sum.subtract(subtotal).abs().compareTo(ONE_CENT) > 0) p.add("The lines add up to " + sum + " but the fee note subtotal is " + subtotal + ".");
        BigDecimal tolerance = ONE_CENT.multiply(BigDecimal.valueOf(lines.size()));
        if (vatSum.subtract(vat).abs().compareTo(tolerance) > 0) p.add("The VAT worked out from the lines (" + vatSum + ") does not match the fee note VAT (" + vat + ").");
        if (subtotal.add(vat).subtract(total).abs().compareTo(ONE_CENT) > 0) p.add("The subtotal plus VAT does not equal the total.");
        return p;
    }

    /** A credit note must say why and may not take back more than is left on the invoice. */
    public static List<String> creditProblems(BigDecimal invoiceSubtotal, BigDecimal invoiceVat, BigDecimal creditedSubtotal, BigDecimal creditedVat,
                                              BigDecimal subtotal, BigDecimal vat, String reason) {
        List<String> p = new ArrayList<>();
        if (blank(reason)) p.add("Give the reason for the credit note.");
        else if (reason.length() > 500) p.add("Keep the reason under 500 characters.");
        if (subtotal == null || vat == null) { p.add("Give the amount before VAT and the VAT."); return p; }
        if (subtotal.signum() <= 0) p.add("The credit amount must be more than zero.");
        if (vat.signum() < 0) p.add("The VAT on a credit note cannot be negative.");
        if (subtotal.scale() > 2 || vat.scale() > 2) p.add("Amounts can have at most two decimal places.");
        if (subtotal.compareTo(invoiceSubtotal.subtract(creditedSubtotal)) > 0)
            p.add("Only " + invoiceSubtotal.subtract(creditedSubtotal) + " (before VAT) is left on the invoice to credit.");
        if (vat.compareTo(invoiceVat.subtract(creditedVat)) > 0)
            p.add("Only " + invoiceVat.subtract(creditedVat) + " of VAT is left on the invoice to credit.");
        return p;
    }

    /** TI-000042 / CN-000007. Sequential per practice and document type, not reset each year. */
    public static String number(String docType, int seq) {
        return ("CREDIT_NOTE".equals(docType) ? "CN-" : "TI-") + String.format("%06d", seq);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
