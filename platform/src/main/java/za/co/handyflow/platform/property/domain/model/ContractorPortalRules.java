package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/** What a contractor may do through a job link (PR-30). Pure. */
public final class ContractorPortalRules {
    private ContractorPortalRules() {}

    public static final int LINK_DAYS = 14;

    /** Null when the link works. */
    public static String linkProblem(String status, Instant expiresAt, Instant now) {
        if (expiresAt == null || expiresAt.isBefore(now)) return "This link has expired. Ask the property manager for a new one.";
        if ("CANCELLED".equals(status) || "COMPLETED".equals(status)) return "This job is closed.";
        return null;
    }

    /** A quote can be sent (or changed) while the job is open for quotes. */
    public static boolean canQuote(String status) { return "QUOTING".equals(status) || "QUOTED".equals(status); }
    public static boolean canDecline(String status) { return "QUOTING".equals(status); }
    /** Completion can be claimed only on an approved job. Staff still confirm it. */
    public static boolean canClaim(String status) { return "APPROVED".equals(status); }

    public static String claimProblem(BigDecimal excl, BigDecimal vat, String invoiceRef) {
        if (excl == null || excl.signum() <= 0) return "Enter the final amount before VAT.";
        if (vat != null && vat.signum() < 0) return "VAT cannot be negative.";
        if (invoiceRef == null || invoiceRef.trim().isEmpty()) return "Enter your invoice number.";
        return null;
    }
}
