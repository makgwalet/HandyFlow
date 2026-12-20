package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * POS-4: which document a sale or refund is, under South African VAT rules. Pure.
 * <p>The thresholds and titles are in this one place on purpose: the wording still needs sign-off from the business's tax
 * practitioner (audit OD-13), and then only this class changes.
 */
final class PosTaxDocRules {
    private PosTaxDocRules() {}

    /** Up to this a VAT vendor need not issue a tax invoice (a till slip is enough). */
    static final BigDecimal NO_INVOICE_UP_TO = new BigDecimal("50.00");
    /** Up to this an abridged tax invoice is allowed; above it a full tax invoice with the buyer's details is needed. */
    static final BigDecimal ABRIDGED_UP_TO = new BigDecimal("5000.00");

    enum Kind {
        RECEIPT("Receipt"),                       // business is not VAT-registered
        CREDIT_SLIP("Credit slip"),               // refund, business is not VAT-registered
        TILL_SLIP("Till slip"),                   // VAT vendor, up to R50
        ABRIDGED_TAX_INVOICE("Abridged tax invoice"),
        TAX_INVOICE("Tax invoice"),
        CREDIT_NOTE("Credit note");               // refund, VAT vendor

        final String title;
        Kind(String title) { this.title = title; }
        boolean showsVat() { return this != RECEIPT && this != CREDIT_SLIP; }
        boolean needsBuyer() { return this == TAX_INVOICE; }
        boolean isRefund() { return this == CREDIT_NOTE || this == CREDIT_SLIP; }
    }

    static Kind kind(boolean vatRegistered, boolean refund, BigDecimal total) {
        if (!vatRegistered) return refund ? Kind.CREDIT_SLIP : Kind.RECEIPT;
        if (refund) return Kind.CREDIT_NOTE;
        BigDecimal t = total == null ? BigDecimal.ZERO : total.abs();
        if (t.compareTo(NO_INVOICE_UP_TO) <= 0) return Kind.TILL_SLIP;
        if (t.compareTo(ABRIDGED_UP_TO) <= 0) return Kind.ABRIDGED_TAX_INVOICE;
        return Kind.TAX_INVOICE;
    }

    /** What a full tax invoice still lacks about the buyer (name and address; the VAT number only if the buyer has one). Empty for other kinds. */
    static List<String> buyerMissing(Kind kind, String name, String address) {
        List<String> out = new ArrayList<>();
        if (!kind.needsBuyer()) return out;
        if (name == null || name.isBlank()) out.add("the buyer's name");
        if (address == null || address.isBlank()) out.add("the buyer's address");
        return out;
    }

    /** Only A4 and an 80 mm slip exist. */
    static String format(String f) { return "SLIP".equalsIgnoreCase(f) ? "SLIP" : "A4"; }
}
