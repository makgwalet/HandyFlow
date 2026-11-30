package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Billing the hours a retainer's client used beyond the committed hours: which hours are still unbilled, what they cost, whether
 * an overage invoice can be made, and what its line says. Pure.
 */
public final class RetainerOverageRules {
    private RetainerOverageRules() {}

    /** Hours already put on a live (not cancelled, not deleted) overage invoice. Parameters: tenant, retainer invoice. */
    public static final String BILLED_SQL = "SELECT COALESCE(SUM(o.hours), 0) FROM inv_retainer_overage o "
            + "JOIN invoices i ON i.id = o.overage_invoice_id AND i.tenant_id = o.tenant_id "
            + "WHERE o.tenant_id = ? AND o.retainer_invoice_id = ? AND i.deleted_at IS NULL AND i.status <> 'CANCELLED'";

    /** Hours over the commitment that no overage invoice covers yet; never negative. */
    public static BigDecimal unbilled(BigDecimal committed, BigDecimal consumed, BigDecimal billed) {
        BigDecimal c = nz(committed), u = nz(consumed), b = nz(billed);
        return u.subtract(c).subtract(b).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** What the hours cost before VAT, to the cent. */
    public static BigDecimal amountExVat(BigDecimal hours, BigDecimal rate) {
        return nz(hours).multiply(nz(rate)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Why an overage invoice cannot be made, or null. */
    public static String problem(String invoiceType, String status, BigDecimal ratePerHour, BigDecimal unbilledHours) {
        if (!"RETAINER".equals(invoiceType)) return "Only a retainer invoice has hours to bill over its commitment.";
        if ("DRAFT".equals(status)) return "Issue the retainer invoice first.";
        if ("CANCELLED".equals(status)) return "This retainer invoice is cancelled.";
        if (ratePerHour == null || ratePerHour.signum() <= 0) return "The retainer has no hourly rate to bill the extra hours at.";
        if (unbilledHours == null || unbilledHours.signum() <= 0) return "No hours over the commitment are waiting to be billed.";
        return null;
    }

    public static String description(BigDecimal hours, BigDecimal committed, String retainerNumber) {
        return plain(hours) + " hrs over the " + plain(committed) + " hrs committed (" + retainerNumber + ")";
    }

    public static String title(String retainerTitle) {
        String t = retainerTitle == null || retainerTitle.isBlank() ? "Retainer" : retainerTitle.trim();
        String s = "Additional hours: " + t;
        return s.length() > 255 ? s.substring(0, 255) : s;
    }

    private static String plain(BigDecimal v) { return nz(v).stripTrailingZeros().toPlainString(); }
    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
