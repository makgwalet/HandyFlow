package za.co.handyflow.platform.compliancetender.application.internal;

import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who may approve what, what an approval covers, and what is still owed before a tender can be submitted (decision 3 of 2026-12-01). Pure: it is given the
 * facts and judges them, so it is tested without a database.
 * <ul>
 *   <li><b>Pricing approval</b> (Commercial Manager) covers the price schedule. Any change to the pricing changes its fingerprint and ends the approval.</li>
 *   <li><b>Technical review</b> (Independent Reviewer) covers the tender details, the requirement responses and the key personnel.</li>
 *   <li><b>Final package approval</b> (Authorised Final Approver) covers the complete built package: its file (by SHA-256), everything it was built from, and the
 *       pricing and technical approvals it rests on. If any of those change, the final approval ends too.</li>
 * </ul>
 * The person who prepared the work may not approve it. A high readiness score does not appear anywhere in here: it can never stand in for an approval.
 */
public final class TenderApprovalRules {

    private TenderApprovalRules() {}

    public enum Stage {
        PRICING("Pricing approval", "Commercial Manager", "COMPLIANCE_PRICING_APPROVE", "pricing"),
        TECHNICAL_REVIEW("Technical response review", "Independent Reviewer", "COMPLIANCE_TECHNICAL_REVIEW", "technical response"),
        FINAL_PACKAGE("Final package approval", "Authorised Final Approver", "COMPLIANCE_PACKAGE_APPROVE", "package");

        private final String label, role, authority, subject;

        Stage(String label, String role, String authority, String subject) {
            this.label = label; this.role = role; this.authority = authority; this.subject = subject;
        }

        public String label() { return label; }
        public String role() { return role; }
        public String authority() { return authority; }
        /** What is being approved, in a few words, for messages. */
        public String subject() { return subject; }
    }

    /** What a step stands at, judged from its newest decision. Only APPROVED counts as done. */
    public enum State { NONE, APPROVED, REJECTED, INVALIDATED }

    public static final int MIN_REASON_LENGTH = 10;

    // ── What each approval covers ────────────────────────────────────────────

    public static String pricingSubject(PackageInputs inputs) { return inputs.pricing(); }

    public static String technicalSubject(PackageInputs inputs) {
        return PackageInputs.hashOf(List.of("details=" + inputs.details(), "requirements=" + inputs.requirements(), "personnel=" + inputs.personnel()));
    }

    /** Null when there is no package: a final approval needs one. */
    public static String finalSubject(UUID packageId, String fileSha256, PackageInputs builtFrom, UUID pricingApprovalId, UUID technicalApprovalId) {
        if (packageId == null) return null;
        return PackageInputs.hashOf(List.of("package=" + packageId, "sha256=" + fileSha256, "inputs=" + (builtFrom == null ? "unknown" : builtFrom.encode()),
                "pricingApproval=" + pricingApprovalId, "technicalApproval=" + technicalApprovalId));
    }

    // ── Who may decide ───────────────────────────────────────────────────────

    /** Null when the person may approve; otherwise the reason, in plain words. */
    public static String approvalProblem(Stage stage, UUID approver, Set<UUID> contributors, Set<String> authorities) {
        if (approver == null) return "Your account could not be identified.";
        if (authorities == null || !authorities.contains(stage.authority())) {
            return "You do not hold the " + stage.role() + " role, so you cannot give the " + stage.label().toLowerCase() + ".";
        }
        if (contributors != null && contributors.contains(approver)) {
            return "You prepared this " + stage.subject() + ", so someone else must give the " + stage.label().toLowerCase() + ".";
        }
        return null;
    }

    /** Null when the person may reject. Rejecting needs the role and a reason; it does not need independence. */
    public static String rejectionProblem(Stage stage, Set<String> authorities, String reason) {
        if (authorities == null || !authorities.contains(stage.authority())) {
            return "You do not hold the " + stage.role() + " role, so you cannot reject the " + stage.subject() + ".";
        }
        if (reason == null || reason.trim().length() < MIN_REASON_LENGTH) {
            return "Give a reason of at least " + MIN_REASON_LENGTH + " characters so the person fixing it knows what to change.";
        }
        return null;
    }

    // ── What is still owed ───────────────────────────────────────────────────

    /** What stops the final approval being given, in plain words; empty when it can be. */
    public static List<String> finalPrerequisites(boolean pricingRequired, boolean packageExists, boolean packageReady, boolean packageOutOfDate, Map<Stage, State> states) {
        List<String> out = new ArrayList<>();
        if (!packageExists) {
            out.add("No submission package has been built yet.");
        } else {
            if (!packageReady) out.add("The newest package is a draft and is not marked ready to submit.");
            if (packageOutOfDate) out.add("The newest package is out of date; build it again first.");
        }
        if (pricingRequired && states.getOrDefault(Stage.PRICING, State.NONE) != State.APPROVED) out.add("The pricing must be approved first.");
        if (states.getOrDefault(Stage.TECHNICAL_REVIEW, State.NONE) != State.APPROVED) out.add("The technical response must be reviewed first.");
        return out;
    }

    /**
     * What stops the tender being submitted for want of approvals. These cannot be overridden: an approval is the control, and an override would defeat it.
     * Pricing is only asked for when the tender needs a price.
     */
    public static List<String> blockers(boolean approvalsRequired, boolean pricingRequired, Map<Stage, State> states) {
        List<String> out = new ArrayList<>();
        if (!approvalsRequired) return out;
        for (Stage stage : Stage.values()) {
            if (stage == Stage.PRICING && !pricingRequired) continue;
            State state = states.getOrDefault(stage, State.NONE);
            switch (state) {
                case APPROVED -> { }
                case NONE -> out.add(stage.label() + " is still to do (" + stage.role() + ").");
                case REJECTED -> out.add(stage.label() + " was rejected. Fix what was raised, then it must be approved again (" + stage.role() + ").");
                case INVALIDATED -> out.add(stage.label() + " no longer applies because the work changed after it was approved. It must be approved again (" + stage.role() + ").");
            }
        }
        return out;
    }

    /** Why an approval ends when the work under it changes, for the history. */
    public static String invalidationReason(Stage stage) {
        return switch (stage) {
            case PRICING -> "The pricing changed after it was approved.";
            case TECHNICAL_REVIEW -> "The tender details, requirements or key personnel changed after the review.";
            case FINAL_PACKAGE -> "The package, or something it was built from or an approval it rests on, changed after the final approval.";
        };
    }
}
