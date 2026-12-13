package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.util.Optional;

/** When an approved change order may be turned into a draft invoice, and what its line says. Pure. */
public final class ChangeInvoiceRules {
    private ChangeInvoiceRules() {}

    public record Refusal(String code, String message) {}

    public static Optional<Refusal> check(String status, boolean clientDisputeOpen, BigDecimal price, boolean projectHasClient,
                                          boolean alreadyInvoiced) {
        if (alreadyInvoiced) return refuse("ALREADY_INVOICED", "This change order already has an invoice. Open it in Invoicing instead of raising another.");
        if (!"APPROVED".equals(status)) return refuse("NOT_APPROVED", "Only an approved change order can be invoiced.");
        if (clientDisputeOpen) return refuse("CLIENT_DISPUTE_OPEN", "The client has an open dispute on this change order. Resolve it before invoicing.");
        if (price == null || price.signum() == 0) return refuse("NOTHING_TO_INVOICE", "This change order has no price, so there is nothing to invoice.");
        if (price.signum() < 0) return refuse("SAVING_IS_A_CREDIT", "A saving is a credit to the client, not an invoice. Raise a credit note in Invoicing.");
        if (!projectHasClient) return refuse("NO_CLIENT", "Choose the client from your customers on the project before invoicing.");
        return Optional.empty();
    }

    private static Optional<Refusal> refuse(String code, String message) { return Optional.of(new Refusal(code, message)); }

    public static String lineDescription(String changeNumber, int revision, String title) {
        String t = title == null || title.isBlank() ? "" : " - " + title.trim();
        return "Variation " + changeNumber + (revision > 1 ? " (revision " + revision + ")" : "") + t;
    }
}
