package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;

/** What a client may send for a pay period, and when. */
public final class InputRules {
    private InputRules() {}

    public static final String VARIABLE_PAY = "VARIABLE_PAY";
    public static final String STARTER = "STARTER";
    public static final String LEAVER = "LEAVER";
    public static final String CHANGE = "CHANGE";

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("10000000");

    public record Draft(String type, Object employeeId, Object componentId, BigDecimal amount,
                        String firstName, String lastName, String idNumber, LocalDate startDate, LocalDate endDate,
                        BigDecimal grossSalary, String bankName, String bankAccount, String bankBranch) {}

    /** Null when the client may still add or change lines: the period is open and the cut-off has not passed. */
    public static String editProblem(String periodStatus, LocalDate cutoff, LocalDate today) {
        if ("CLOSED".equals(periodStatus)) return "This period is closed.";
        if ("SUBMITTED".equals(periodStatus)) return "This period has been submitted. Reopen it to make changes.";
        if (cutoff != null && today.isAfter(cutoff)) return "The cut-off for this period has passed. Ask your consultant to extend it.";
        return null;
    }

    /** A client may take a submission back until the cut-off, as long as the bureau has not started on it. */
    public static String reopenProblem(String periodStatus, LocalDate cutoff, LocalDate today, boolean anyDecided) {
        if (!"SUBMITTED".equals(periodStatus)) return "Only a submitted period can be reopened.";
        if (anyDecided) return "Your consultant has already started on this submission.";
        if (cutoff != null && today.isAfter(cutoff)) return "The cut-off for this period has passed. Ask your consultant to reopen it.";
        return null;
    }

    public static String lineProblem(Draft d) {
        if (d.type() == null) return "Choose what you are sending.";
        switch (d.type()) {
            case VARIABLE_PAY -> {
                if (d.employeeId() == null) return "Choose the employee.";
                if (d.componentId() == null) return "Choose the pay item.";
                return amountProblem(d.amount());
            }
            case STARTER -> {
                if (blank(d.firstName()) || blank(d.lastName())) return "Enter the new employee's first name and surname.";
                if (d.startDate() == null) return "Enter the start date.";
                if (d.grossSalary() == null || d.grossSalary().signum() <= 0) return "Enter the monthly gross salary.";
                if (d.grossSalary().compareTo(MAX_AMOUNT) > 0) return "That salary is too large.";
                if (!blank(d.idNumber()) && !d.idNumber().trim().matches("\\d{13}")) return "A South African ID number has 13 digits.";
                return null;
            }
            case LEAVER -> {
                if (d.employeeId() == null) return "Choose the employee who is leaving.";
                return d.endDate() == null ? "Enter the last day of work." : null;
            }
            case CHANGE -> {
                if (d.employeeId() == null) return "Choose the employee.";
                boolean bank = !blank(d.bankName()) || !blank(d.bankAccount()) || !blank(d.bankBranch());
                if (d.grossSalary() == null && !bank) return "Enter a new salary or new bank details.";
                if (d.grossSalary() != null && (d.grossSalary().signum() <= 0 || d.grossSalary().compareTo(MAX_AMOUNT) > 0)) return "Enter a valid salary.";
                if (bank && (blank(d.bankName()) || blank(d.bankAccount()) || blank(d.bankBranch()))) return "Enter the bank, account number and branch code together.";
                return null;
            }
            default -> { return "Unknown line type."; }
        }
    }

    private static String amountProblem(BigDecimal a) {
        if (a == null || a.signum() <= 0) return "Enter an amount above zero.";
        if (a.compareTo(MAX_AMOUNT) > 0) return "That amount is too large.";
        if (a.scale() > 2) return "An amount has at most two decimals.";
        return null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
