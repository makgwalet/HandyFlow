package za.co.handyflow.platform.supplychain.application.internal;

import java.util.Set;

/** SC-7 (POPIA): when a supplier's personal contact details may be anonymised. Pure. Financial records are never touched. */
public final class ScSupplierPrivacyRules {
    private ScSupplierPrivacyRules() {}

    public static final int MIN_YEARS = 2;
    public static final int DEFAULT_YEARS = 5;
    public static final Set<String> INACTIVE_STATUSES = Set.of("INACTIVE", "BLACKLISTED");

    /** What the company tells suppliers about their details. Shown on the supplier record and the portal sign-up page. */
    public static final String NOTICE =
            "We keep your company and contact details to place orders, receive goods, pay invoices and meet our legal duties. "
          + "Your contact person's name, email and phone are used only for that. Invoices and payment records are kept for at least five years "
          + "because tax law requires it. If we stop buying from you, we remove your contact person's details after a retention period. "
          + "You can ask us what we hold about you, or to correct it.";

    public static String yearsProblem(int years) {
        if (years < MIN_YEARS) return "The retention period must be at least " + MIN_YEARS + " years";
        if (years > 50) return "The retention period is too long";
        return null;
    }

    /** Null means fine. Only inactive suppliers with nothing still open may be anonymised. */
    public static String anonymiseProblem(String status, int openOrders, int openInvoices, boolean alreadyDone) {
        if (alreadyDone) return "This supplier's contact details have already been removed";
        if (status == null || !INACTIVE_STATUSES.contains(status)) return "Only an inactive supplier's contact details can be removed";
        if (openOrders > 0) return "The supplier still has " + openOrders + " open purchase order" + (openOrders == 1 ? "" : "s");
        if (openInvoices > 0) return "The supplier still has " + openInvoices + " unpaid invoice" + (openInvoices == 1 ? "" : "s");
        return null;
    }
}
