package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Comparing the journal lines Accounting holds with the lines Property would post today (PR-17). Pure. */
public final class GlAuditRules {
    private GlAuditRules() {}

    public record Actual(String account, BigDecimal debit, BigDecimal credit) {
        public boolean isDebit() { return debit != null && debit.signum() > 0; }
        public BigDecimal amount() { return isDebit() ? debit : credit; }
    }

    /** True when every expected line is there with the same account, side and amount, and nothing else is. A BANK line may be any account. */
    public static boolean matches(List<PropertyGlRules.Line> expected, List<Actual> actual) {
        List<Actual> left = new ArrayList<>(actual);
        for (PropertyGlRules.Line e : expected) {
            if (PropertyGlRules.BANK.equals(e.account())) continue;
            if (!take(left, e.account(), e.debit(), e.amount())) return false;
        }
        for (PropertyGlRules.Line e : expected) {
            if (!PropertyGlRules.BANK.equals(e.account())) continue;
            if (!take(left, null, e.debit(), e.amount())) return false;
        }
        return left.isEmpty();
    }

    private static boolean take(List<Actual> left, String account, boolean debit, BigDecimal amount) {
        for (int i = 0; i < left.size(); i++) {
            Actual a = left.get(i);
            if ((account == null || account.equals(a.account())) && a.isDebit() == debit && a.amount() != null && a.amount().compareTo(amount) == 0) { left.remove(i); return true; }
        }
        return false;
    }

    public static String describeExpected(List<PropertyGlRules.Line> lines) {
        List<String> s = new ArrayList<>();
        for (PropertyGlRules.Line l : lines) s.add(l.account() + (l.debit() ? " Dr " : " Cr ") + l.amount().toPlainString());
        return String.join("; ", s);
    }

    public static String describeActual(List<Actual> lines) {
        List<String> s = new ArrayList<>();
        for (Actual l : lines) s.add(l.account() + (l.isDebit() ? " Dr " : " Cr ") + (l.amount() == null ? "0" : l.amount().toPlainString()));
        return String.join("; ", s);
    }

    /**
     * Null when the range covers every affected transaction, otherwise the problem. The start must be on or before the earliest affected date:
     * it is never the current month or year by default.
     */
    public static String rangeProblem(LocalDate from, LocalDate to, LocalDate earliest, LocalDate latest) {
        if (from == null || to == null) return "Both dates are needed.";
        if (to.isBefore(from)) return "The end date is before the start date.";
        if (earliest != null && from.isAfter(earliest)) return "The start date must be on or before the earliest affected transaction (" + earliest + ").";
        if (latest != null && to.isBefore(latest)) return "The end date must be on or after the latest affected transaction (" + latest + ").";
        return null;
    }

    public static boolean isLive(String status) { return Set.of("POSTED", "DRAFT").contains(status); }
}
