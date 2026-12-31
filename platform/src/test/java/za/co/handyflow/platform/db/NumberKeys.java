package za.co.handyflow.platform.db;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The rule for a number that a company gives to its own records (work order, invoice, credit note): it may repeat in another company,
 * so its unique key names the company, or a record that belongs to one company (client_id, event_id).
 */
final class NumberKeys {

    private NumberKeys() {}

    /** Keys that are for the whole platform on purpose, as table.column. Add one only when the value alone must find the record, or when HandyFlow gives the number. */
    static final Map<String, String> PLATFORM_WIDE = Map.of(
            "security_checkpoints.qr_code", "a scanned code must find one checkpoint",
            "event_guests.qr_code", "a scanned ticket must find one guest",
            "security_guards.employee_code", "guards sign in with this code before their company is known",
            "contracts.verify_code", "anyone with a printed contract checks it by this code",
            "billing_invoices.invoice_number", "HandyFlow's own invoices",
            "billing_credit_notes.credit_number", "HandyFlow's own credit notes",
            "admin_tenant_invoices.invoice_number", "HandyFlow's own invoices, the older table",
            "payment_transactions.reference", "HandyFlow's own payments: the provider sends back only this reference");

    /** Columns that hold an invoice or credit note number which the table does not give out itself, as table.column: a copy of the number of another record, or a supplier's number. */
    static final Map<String, String> NOT_ITS_OWN = Map.ofEntries(
            Map.entry("ag_sales_allocations.invoice_number", "the invoice made for the sale"),
            Map.entry("change_orders.invoice_number", "the invoice made for the change"),
            Map.entry("clinic_claim_adjustments.credit_note_no", "the medical scheme's or the clinic's credit note behind the adjustment, typed in"),
            Map.entry("compliance_billing_events.invoice_number", "the invoice made for the event"),
            Map.entry("cre_retainer_periods.invoice_number", "the invoice made for the month"),
            Map.entry("earthmoving_hire_charges.invoice_number", "the invoice made for the hire"),
            Map.entry("fuel_deliveries.invoice_number", "the invoice made for the delivery"),
            Map.entry("fuel_invoice_attempts.invoice_number", "the invoice that the attempt made"),
            Map.entry("fuel_truck_stop_stays.invoice_number", "the invoice made for the stay"),
            Map.entry("fuel_truck_stop_tabs.invoice_number", "the invoice made for the tab, which can cover more than one"),
            Map.entry("pos_transactions.invoice_number", "the invoice made for the sale on account"),
            Map.entry("ap_credit_notes.credit_note_number", "the supplier's number: unique for each supplier"),
            Map.entry("facility_vendor_invoices.invoice_number", "the supplier's number: unique for each supplier"),
            Map.entry("fuel_supplier_invoices.invoice_number", "the supplier's number: unique for each supplier"),
            Map.entry("billing_invoices.invoice_number", "HandyFlow's own invoices: unique on the whole platform"),
            Map.entry("billing_credit_notes.credit_number", "HandyFlow's own credit notes: unique on the whole platform"),
            Map.entry("admin_tenant_invoices.invoice_number", "HandyFlow's own invoices, the older table"));

    private static final Pattern INVOICE = Pattern.compile("(^|_)(invoice|credit|credit_note|debit_note|fee_note)_(number|num|no)$"), INVOICES = Pattern.compile("(invoice|credit_note|debit_note|fee_note)s$");

    static boolean isInvoiceNumber(String table, String column) {
        return INVOICE.matcher(column).find() || INVOICES.matcher(table).find() && List.of("number", "num", "no").contains(column);
    }

    /**
     * Whether this key lets a company use the number only once. A key may leave out rows without a number, and old repeats that wait for a decision (V1551); any other
     * condition, such as one on the status, would let a cancelled invoice's number be used again.
     */
    static boolean onceInCompany(String column, List<String> columns, String where) {
        String w = where == null ? "" : where.toLowerCase(java.util.Locale.ROOT).replaceAll("[()\\s;]+", " ").trim();
        return columns.size() == 2 && columns.contains("tenant_id") && columns.contains(column) && (w.isEmpty() || w.equals("not number_repeated") || w.equals(column + " is not null"));
    }

    private static final Pattern NUMBER = Pattern.compile("(^|_)(number|num|no|code|reference|ref|seq|sequence)$");

    static boolean isNumber(String column) { return NUMBER.matcher(column).find(); }

    /** The number column that makes this key wrong, as table.column, or null when the key is right. */
    static String wrong(String table, List<String> columns) {
        if (columns.stream().anyMatch(c -> c.endsWith("_id"))) return null;
        return columns.stream().filter(NumberKeys::isNumber).map(c -> table + "." + c).filter(c -> !PLATFORM_WIDE.containsKey(c)).findFirst().orElse(null);
    }
}
