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

    private static final Pattern NUMBER = Pattern.compile("(^|_)(number|num|no|code|reference|ref|seq|sequence)$");

    static boolean isNumber(String column) { return NUMBER.matcher(column).find(); }

    /** The number column that makes this key wrong, as table.column, or null when the key is right. */
    static String wrong(String table, List<String> columns) {
        if (columns.stream().anyMatch(c -> c.endsWith("_id"))) return null;
        return columns.stream().filter(NumberKeys::isNumber).map(c -> table + "." + c).filter(c -> !PLATFORM_WIDE.containsKey(c)).findFirst().orElse(null);
    }
}
