package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure rules for insurance claims: which status may follow which, what must be recorded at each step, and the money sums. */
public final class ClaimRules {
    private ClaimRules() {}

    public static final List<String> TYPES = List.of("ACCIDENT", "THEFT", "FIRE", "WEATHER", "DAMAGE", "LIABILITY", "LOSS", "OTHER");
    public static final List<String> DOC_TYPES = List.of("PHOTO", "POLICE_REPORT", "STATEMENT", "QUOTE", "INVOICE", "ASSESSOR_REPORT", "LETTER", "OTHER");

    /** Statuses in the order a claim normally moves through them. */
    public static final List<String> STATUSES = List.of("DRAFT", "REPORTED", "UNDER_REVIEW", "READY_TO_SUBMIT", "SUBMITTED", "ACKNOWLEDGED", "ASSESSMENT",
            "DECISION_PENDING", "APPROVED", "PARTIALLY_APPROVED", "REJECTED", "DISPUTED", "SETTLED", "CLOSED", "WITHDRAWN", "REOPENED");

    private static final Map<String, Set<String>> NEXT = Map.ofEntries(
            Map.entry("DRAFT", Set.of("REPORTED", "WITHDRAWN")),
            Map.entry("REPORTED", Set.of("UNDER_REVIEW", "READY_TO_SUBMIT", "WITHDRAWN")),
            Map.entry("UNDER_REVIEW", Set.of("READY_TO_SUBMIT", "WITHDRAWN")),
            Map.entry("READY_TO_SUBMIT", Set.of("SUBMITTED", "WITHDRAWN")),
            Map.entry("SUBMITTED", Set.of("ACKNOWLEDGED", "ASSESSMENT", "DECISION_PENDING", "WITHDRAWN")),
            Map.entry("ACKNOWLEDGED", Set.of("ASSESSMENT", "DECISION_PENDING", "WITHDRAWN")),
            Map.entry("ASSESSMENT", Set.of("DECISION_PENDING", "WITHDRAWN")),
            Map.entry("DECISION_PENDING", Set.of("APPROVED", "PARTIALLY_APPROVED", "REJECTED", "DISPUTED", "WITHDRAWN")),
            Map.entry("APPROVED", Set.of("SETTLED", "DISPUTED")),
            Map.entry("PARTIALLY_APPROVED", Set.of("SETTLED", "DISPUTED")),
            Map.entry("REJECTED", Set.of("DISPUTED", "CLOSED")),
            Map.entry("DISPUTED", Set.of("APPROVED", "PARTIALLY_APPROVED", "REJECTED", "WITHDRAWN", "CLOSED")),
            Map.entry("SETTLED", Set.of("CLOSED")),
            Map.entry("WITHDRAWN", Set.of("CLOSED", "REOPENED")),
            Map.entry("CLOSED", Set.of("REOPENED")),
            Map.entry("REOPENED", Set.of("READY_TO_SUBMIT", "SUBMITTED", "ASSESSMENT", "DECISION_PENDING", "WITHDRAWN")));

    public static Set<String> next(String from) { return NEXT.getOrDefault(from, Set.of()); }
    public static boolean canMove(String from, String to) { return next(from).contains(to); }

    /** A claim is open until it is closed or withdrawn. */
    public static boolean isOpen(String status) { return !"CLOSED".equals(status) && !"WITHDRAWN".equals(status); }
    /** Details (what happened, to whom) can be corrected until the claim goes to the insurer. */
    public static boolean detailsEditable(String status) { return Set.of("DRAFT", "REPORTED", "UNDER_REVIEW", "READY_TO_SUBMIT", "REOPENED").contains(status); }
    /** Statuses in which the claim still has to be sent to the insurer. */
    public static boolean beforeSubmission(String status) { return detailsEditable(status); }

    /** What the person typed for a step. Nulls mean "not given". */
    public record Step(String insurerReference, LocalDate submittedOn, BigDecimal submittedAmount, BigDecimal approvedAmount, BigDecimal excessAmount,
                       BigDecimal settlementAmount, LocalDate settledOn, String reason, String note) {}

    /** The claim's figures already on record. */
    public record Record(String insurerReference, BigDecimal submittedAmount, BigDecimal approvedAmount) {}

    /** First problem with moving {@code from} -> {@code to} with this information, or null. */
    public static String problem(String from, String to, Step s, Record r) {
        if (!STATUSES.contains(to)) return "Unknown status " + to;
        if (!canMove(from, to)) return "A claim that is " + from + " cannot go to " + to;
        boolean hasRef = notBlank(s.insurerReference()) || notBlank(r.insurerReference());
        switch (to) {
            case "SUBMITTED" -> { if (s.submittedAmount() == null || s.submittedAmount().signum() <= 0) return "Enter the amount claimed"; }
            case "ACKNOWLEDGED" -> { if (!hasRef) return "Enter the insurer's claim reference"; }
            case "APPROVED" -> { if (s.approvedAmount() == null || s.approvedAmount().signum() <= 0) return "Enter the amount the insurer approved"; }
            case "PARTIALLY_APPROVED" -> {
                if (s.approvedAmount() == null || s.approvedAmount().signum() <= 0) return "Enter the amount the insurer approved";
                if (r.submittedAmount() != null && s.approvedAmount().compareTo(r.submittedAmount()) >= 0) return "A partial approval must be less than the amount claimed";
                if (!notBlank(s.reason())) return "Record the insurer's reason";
            }
            case "REJECTED" -> { if (!notBlank(s.reason())) return "Record the insurer's reason"; }
            case "DISPUTED" -> { if (!notBlank(s.reason())) return "Say what you are disputing"; }
            case "SETTLED" -> {
                if (r.approvedAmount() == null) return "Record the approval before settling";
                if (s.settlementAmount() != null && s.settlementAmount().signum() < 0) return "The settlement cannot be negative";
            }
            case "CLOSED" -> { if (!notBlank(s.note()) && !notBlank(s.reason())) return "Add a closing note"; }
            case "WITHDRAWN", "REOPENED" -> { if (!notBlank(s.reason())) return "Give a reason"; }
            default -> { }
        }
        for (BigDecimal v : new BigDecimal[]{s.submittedAmount(), s.approvedAmount(), s.excessAmount()}) if (v != null && v.signum() < 0) return "Amounts cannot be negative";
        return null;
    }

    /** What the insurer pays after the excess; never below zero. */
    public static BigDecimal netSettlement(BigDecimal approved, BigDecimal excess) {
        if (approved == null) return BigDecimal.ZERO;
        BigDecimal net = approved.subtract(excess == null ? BigDecimal.ZERO : excess);
        return net.signum() < 0 ? BigDecimal.ZERO : net;
    }

    /** Money still uncertain on an open claim: the claimed or estimated amount, or what was approved. Settled claims carry no reserve. */
    public static BigDecimal reserve(String status, BigDecimal estimatedLoss, BigDecimal submitted, BigDecimal approved) {
        if (!isOpen(status) || "SETTLED".equals(status) || "REJECTED".equals(status)) return BigDecimal.ZERO;
        if (("APPROVED".equals(status) || "PARTIALLY_APPROVED".equals(status)) && approved != null) return approved;
        BigDecimal v = submitted != null ? submitted : estimatedLoss;
        return v == null ? BigDecimal.ZERO : v;
    }

    /** NONE, SUBMIT_SOON (3 days or less), SUBMIT_OVERDUE, or ACTION_DUE. A flag for a person to look at, never a statement of what the policy requires. */
    public static String attention(String status, LocalDate notifyBy, LocalDate nextActionOn, LocalDate today) {
        if (!isOpen(status)) return "NONE";
        if (beforeSubmission(status) && notifyBy != null) {
            if (notifyBy.isBefore(today)) return "SUBMIT_OVERDUE";
            if (!notifyBy.isAfter(today.plusDays(3))) return "SUBMIT_SOON";
        }
        if (nextActionOn != null && !nextActionOn.isAfter(today)) return "ACTION_DUE";
        return "NONE";
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }
}
