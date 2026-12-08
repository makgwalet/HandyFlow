package za.co.handyflow.platform.accountant.application.internal;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Pure rules for versioned tax rule sets and their approval. Nothing here decides what the tax rules are. */
public final class TaxRuleRules {
    private TaxRuleRules() {}

    public static final Set<String> KEYS = Set.of("DEADLINES", "VAT_INVOICE");
    public static final String PENDING = "TAX_RULES_PENDING_APPROVAL", APPROVED = "APPROVED";

    public record Set_(UUID id, int version, String status, LocalDate effectiveFrom) {}

    public static String proposeProblem(String key, LocalDate effectiveFrom, String summary, String content) {
        if (key == null || !KEYS.contains(key)) return "Choose which rules these are: deadlines or VAT invoice.";
        if (effectiveFrom == null) return "Say the date these rules take effect from.";
        if (blank(summary)) return "Add a short summary of what changed.";
        if (summary.length() > 300) return "Keep the summary under 300 characters.";
        if (blank(content)) return "Add the rules themselves.";
        if ("DEADLINES".equals(key)) return DeadlineSettings.parse(content).problem();
        return null;
    }

    /** Approval needs the named reviewer, their registration number, the date and the reference, and a second person. */
    public static String approvalProblem(String status, String reviewerName, String registration, LocalDate approvedOn,
                                         String reference, UUID proposer, UUID approver, LocalDate today) {
        if (!"SUBMITTED".equals(status)) return "Only a submitted rule set can be approved.";
        if (blank(reviewerName)) return "Name the tax practitioner who reviewed these rules.";
        if (blank(registration)) return "Give the practitioner's professional body registration number.";
        if (approvedOn == null) return "Give the date the practitioner approved the rules.";
        if (today != null && approvedOn.isAfter(today)) return "The approval date cannot be in the future.";
        if (blank(reference)) return "Give the SARS or legislative reference the rules rest on.";
        if (approver == null) return "Your user could not be identified.";
        if (approver.equals(proposer)) return "A different person must approve: whoever proposed the rules cannot approve them.";
        return null;
    }

    /** The approved version in force on a date: the latest effective date on or before it, then the highest version. */
    public static Set_ activeOn(List<Set_> sets, LocalDate date) {
        return sets.stream().filter(s -> APPROVED.equals(s.status()) && !s.effectiveFrom().isAfter(date))
                .max(Comparator.comparing(Set_::effectiveFrom).thenComparingInt(Set_::version)).orElse(null);
    }

    /** TAX_RULES_PENDING_APPROVAL until a set is approved and in force. */
    public static String state(List<Set_> sets, LocalDate today) {
        return activeOn(sets, today) == null ? PENDING : APPROVED;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
