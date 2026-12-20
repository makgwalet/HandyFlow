package za.co.handyflow.platform.insurance.domain.model;

import java.time.LocalDate;

/** Rules for sending a premium to Accounts Payable as a bill. */
public final class PayablesRules {
    private PayablesRules() {}

    public static final String SOURCE = "INSURANCE";

    /** Bill number: unique per instalment because a policy has one instalment per due date. Max 80 characters. */
    public static String billNumber(String policyNumber, LocalDate due) {
        String p = policyNumber == null ? "" : policyNumber.trim().replaceAll("\\s+", "-");
        String n = "INS-" + p + "-" + due;
        return n.length() > 80 ? n.substring(0, 80) : n;
    }

    public static String description(String policyNumber, String insurer, LocalDate due) {
        return "Insurance premium " + policyNumber + (insurer == null || insurer.isBlank() ? "" : " (" + insurer.trim() + ")") + " due " + due;
    }

    /** @return why the premium cannot be sent as a bill, or null when it can */
    public static String problem(String status, boolean hasBill, String postingStatus) {
        if (hasBill) return "This payment is already a bill in Accounts Payable";
        if (!"DUE".equals(status)) return "Only a payment that is still due can be sent to Accounts Payable";
        if (postingStatus != null) return "This payment is already in Accounts";
        return null;
    }

    /** Words for the bill's state in AP. */
    public static String statusLabel(String s) {
        if (s == null) return "Not found";
        return switch (s) {
            case "DRAFT" -> "Waiting for approval";
            case "SECOND_APPROVAL" -> "Waiting for second approval";
            case "APPROVED" -> "Approved, to be paid";
            case "PARTIALLY_PAID" -> "Part paid";
            case "PAID" -> "Paid";
            case "OVERDUE" -> "Overdue";
            case "REJECTED" -> "Rejected";
            case "CANCELLED" -> "Cancelled";
            default -> s;
        };
    }
}
