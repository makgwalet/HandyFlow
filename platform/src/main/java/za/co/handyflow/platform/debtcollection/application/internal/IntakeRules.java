package za.co.handyflow.platform.debtcollection.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Finds customers with overdue invoices that no collection case covers yet. Pure: no database, no clock (today is passed in).
 * A customer who already has an open case, and any invoice already on a case, is left out.
 */
public final class IntakeRules {

    private IntakeRules() {}

    public record Inv(UUID id, UUID customerId, LocalDate dueDate, BigDecimal owed) {}

    public record Suggestion(UUID customerId, int overdueCount, BigDecimal overdueOwed, int oldestDaysOverdue, BigDecimal allOutstanding, List<UUID> invoiceIds) {}

    /** @param walkIn invoices with no customer (cannot become a case); @param noDueDate outstanding invoices with no due date, not counted as overdue */
    public record Result(List<Suggestion> suggestions, int walkInInvoices, int noDueDate) {}

    public static Result suggest(List<Inv> invoices, LocalDate today, int minDaysOverdue, BigDecimal minBalance,
                                 Set<UUID> invoicesOnCases, Set<UUID> customersWithOpenCase) {
        int minDays = Math.max(1, minDaysOverdue);
        BigDecimal minOwed = minBalance == null ? BigDecimal.ZERO : minBalance.max(BigDecimal.ZERO);
        Map<UUID, List<Inv>> byCustomer = new HashMap<>();
        int walkIn = 0, noDue = 0;
        for (Inv i : invoices) {
            if (i.owed() == null || i.owed().signum() <= 0 || invoicesOnCases.contains(i.id())) continue;
            if (i.customerId() == null) { walkIn++; continue; }
            if (customersWithOpenCase.contains(i.customerId())) continue;
            if (i.dueDate() == null) { noDue++; }
            byCustomer.computeIfAbsent(i.customerId(), k -> new ArrayList<>()).add(i);
        }
        List<Suggestion> out = new ArrayList<>();
        for (Map.Entry<UUID, List<Inv>> e : byCustomer.entrySet()) {
            BigDecimal all = BigDecimal.ZERO, overdue = BigDecimal.ZERO;
            int count = 0, oldest = 0;
            List<UUID> ids = new ArrayList<>();
            for (Inv i : e.getValue()) {
                all = all.add(i.owed());
                if (i.dueDate() == null) continue;
                long days = ChronoUnit.DAYS.between(i.dueDate(), today);
                if (days >= minDays) { overdue = overdue.add(i.owed()); count++; oldest = (int) Math.max(oldest, days); ids.add(i.id()); }
            }
            if (count > 0 && overdue.compareTo(minOwed) >= 0) out.add(new Suggestion(e.getKey(), count, overdue, oldest, all, ids));
        }
        out.sort(Comparator.comparing(Suggestion::overdueOwed).reversed().thenComparing(Suggestion::customerId));
        return new Result(out, walkIn, noDue);
    }
}
