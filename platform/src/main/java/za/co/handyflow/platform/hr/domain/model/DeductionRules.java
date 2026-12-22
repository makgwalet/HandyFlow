package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Agreed deductions from net pay: what may be entered, and what a pay can bear. Pure, no database.
 * <p>
 * A deduction is taken after tax, so it changes neither earnings nor PAYE, UIF or SDL. When net pay is not enough, a deduction is taken in
 * part, in priority order, and the rest of the debt stays owing: a shortfall is not added to the next instalment. The order and the limits the
 * law puts on deductions (a court order, a written agreement, what may be taken from a person's pay) are for the company's labour adviser.
 */
public final class DeductionRules {

    private DeductionRules() {}

    public static final String LOAN = "LOAN", UNION_DUES = "UNION_DUES", GARNISHEE = "GARNISHEE", STAFF_PURCHASE = "STAFF_PURCHASE", OTHER = "OTHER";
    public static final List<String> KINDS = List.of(LOAN, UNION_DUES, GARNISHEE, STAFF_PURCHASE, OTHER);
    public static final String ACTIVE = "ACTIVE", PAUSED = "PAUSED", CANCELLED = "CANCELLED";
    public static final BigDecimal MAX_AMOUNT = new BigDecimal("10000000");
    public static final int MAX_DAYS_AHEAD = 366;
    /** Restricted evidence: only these screens can open the consent files. */
    public static final String SOURCE = "restricted-hr-deduction";
    public static final String ENTITY = "DEDUCTION";
    public static final int MAX_FILES = 10;

    /** A debt with a total (it ends when paid) as against a running deduction such as union dues. */
    public static boolean needsTotal(String kind) { return LOAN.equals(kind) || GARNISHEE.equals(kind) || STAFF_PURCHASE.equals(kind); }

    public static String label(String kind) {
        return switch (kind == null ? "" : kind) {
            case LOAN -> "Loan repayment";
            case UNION_DUES -> "Union dues";
            case GARNISHEE -> "Attachment order (garnishee)";
            case STAFF_PURCHASE -> "Staff purchase";
            case OTHER -> "Other deduction";
            default -> String.valueOf(kind);
        };
    }

    /** Null when a deduction may be entered. */
    public static String addProblem(String kind, String description, BigDecimal instalment, BigDecimal total, LocalDate start, Integer priority,
                                    String consentRef, LocalDate today, LocalDate employmentStart, boolean forSelf) {
        if (forSelf) return "You cannot enter a deduction for yourself. Ask another payroll user.";
        if (kind == null || !KINDS.contains(kind)) return "Choose the kind of deduction.";
        if (description == null || description.isBlank()) return "Describe the deduction (for example, \"Staff loan, March 2027\").";
        if (description.trim().length() > 200) return "The description is too long (200 characters at most).";
        if (instalment == null || instalment.signum() <= 0) return "Enter the amount taken each pay.";
        if (instalment.scale() > 2) return "Use at most two decimals for the amount.";
        if (instalment.compareTo(MAX_AMOUNT) > 0) return "That amount is too large.";
        if (needsTotal(kind) && total == null) return "Enter the total owed, so the deduction stops when it is paid.";
        if (total != null) {
            if (total.signum() <= 0) return "The total owed must be more than zero.";
            if (total.scale() > 2) return "Use at most two decimals for the total.";
            if (total.compareTo(MAX_AMOUNT) > 0) return "That total is too large.";
            if (instalment.compareTo(total) > 0) return "The amount taken each pay cannot be more than the total owed.";
        }
        if (start == null) return "Say from which pay it starts.";
        if (start.isAfter(today.plusDays(MAX_DAYS_AHEAD))) return "That date is more than a year away. Check the year.";
        if (employmentStart != null && start.isBefore(employmentStart.withDayOfMonth(1))) return "A deduction cannot start before the employee did (" + employmentStart + ").";
        if (priority != null && (priority < 1 || priority > 1000)) return "Priority is a number from 1 to 1000; the lowest is taken first.";
        String c = consentRef == null ? "" : consentRef.trim();
        if (c.length() < 5) return "Name the signed consent, court order or agreement this rests on (at least a few words), so it can be found later.";
        if (c.length() > 300) return "The consent or order reference is too long (300 characters at most).";
        return null;
    }

    public static String reasonProblem(String reason) {
        if (reason == null || reason.trim().length() < 5) return "Give the reason.";
        return reason.trim().length() > 300 ? "The reason is too long (300 characters at most)." : null;
    }

    /** Null when the instalment may change to this. */
    public static String instalmentProblem(BigDecimal instalment, BigDecimal total, String reason) {
        if (instalment == null || instalment.signum() <= 0) return "Enter the amount taken each pay.";
        if (instalment.scale() > 2) return "Use at most two decimals for the amount.";
        if (instalment.compareTo(MAX_AMOUNT) > 0) return "That amount is too large.";
        if (total != null && instalment.compareTo(total) > 0) return "The amount taken each pay cannot be more than the total owed.";
        return reasonProblem(reason);
    }

    public static String statusChangeProblem(String from, String to, String reason) {
        if (CANCELLED.equals(from)) return "This deduction has been cancelled and cannot be changed.";
        if (from.equals(to)) return "It is already " + to.toLowerCase() + ".";
        if (PAUSED.equals(to) && !ACTIVE.equals(from)) return "Only an active deduction can be paused.";
        if (ACTIVE.equals(to) && !PAUSED.equals(from)) return "Only a paused deduction can be resumed.";
        return reasonProblem(reason);
    }

    /** What is still owed: the total less what pay runs took; null for a deduction with no total. */
    public static BigDecimal balance(BigDecimal total, BigDecimal taken) {
        if (total == null) return null;
        BigDecimal b = total.subtract(taken == null ? BigDecimal.ZERO : taken);
        return b.signum() < 0 ? BigDecimal.ZERO : b;
    }

    /** One deduction due this pay. {@code balance} is null when it has no total. */
    public record Due(UUID id, String description, int priority, java.time.Instant createdAt, BigDecimal instalment, BigDecimal balance) {}

    /** What one deduction takes this pay: {@code amount} against {@code due} (the instalment, or what is left owing if less). */
    public record Take(UUID id, String description, BigDecimal due, BigDecimal amount) {
        public boolean partial() { return amount.compareTo(due) < 0; }
    }

    /**
     * What a pay takes. Lowest priority number first, then in the order entered. Each takes its instalment, or what is left owing if that is
     * less, or what is left of net pay if that is less. A deduction that gets nothing is not listed as a take but is reported by the caller.
     */
    public static List<Take> plan(List<Due> dues, BigDecimal netPay) {
        BigDecimal left = netPay == null || netPay.signum() < 0 ? BigDecimal.ZERO : netPay;
        List<Due> sorted = new ArrayList<>(dues);
        sorted.sort(Comparator.comparingInt(Due::priority).thenComparing(Due::createdAt, Comparator.nullsLast(Comparator.naturalOrder())));
        List<Take> out = new ArrayList<>();
        for (Due d : sorted) {
            BigDecimal due = d.balance() == null ? d.instalment() : d.instalment().min(d.balance());
            if (due.signum() <= 0) continue;
            BigDecimal amount = due.min(left);
            out.add(new Take(d.id(), d.description(), due, amount.signum() < 0 ? BigDecimal.ZERO : amount));
            left = left.subtract(amount);
        }
        return out;
    }

    /** The accepted files and sizes are the same as for employee relations evidence. */
    public static String fileProblem(String fileName, long size, byte[] head, int active) {
        String name = ErEvidenceRules.safeName(fileName);
        if (name.isEmpty()) return "The file has no name.";
        if (size <= 0) return "The file is empty.";
        if (size > ErEvidenceRules.MAX_BYTES) return "The file is too large (" + (ErEvidenceRules.MAX_BYTES / (1024 * 1024)) + " MB at most).";
        if (ErEvidenceRules.contentType(name) == null) return "That type of file is not accepted. Use " + ErEvidenceRules.acceptedList() + ".";
        if (!ErEvidenceRules.looksLike(ErEvidenceRules.extension(name), head)) return "The file does not look like a ." + ErEvidenceRules.extension(name) + " file.";
        if (active >= MAX_FILES) return "A deduction can hold at most " + MAX_FILES + " files.";
        return null;
    }
}
