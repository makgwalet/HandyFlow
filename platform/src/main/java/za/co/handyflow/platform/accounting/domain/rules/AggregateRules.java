package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The reports used to load every journal and every line into memory and add them up there. The database adds them up now
 * (one row per account, not one per line), and these functions turn those totals into exactly what the unchanged report
 * rules ({@link PositionReportRules}, {@link VatReturnRules}) and the income/expense figures used to be given, so the
 * reports show the same numbers as before (audit section 6, item 9).
 */
public final class AggregateRules {

    private AggregateRules() {}

    /** Debits and credits added up for one account over some set of journal lines. */
    public record Sums(BigDecimal debit, BigDecimal credit) {
        public Sums { debit = nz(debit); credit = nz(credit); }
        public BigDecimal net() { return debit.subtract(credit); }
    }

    /** One row of the position query: an account's totals dated before the financial year starts, or from it onwards. */
    public record Group(UUID accountId, boolean beforeStart, BigDecimal debit, BigDecimal credit) {}

    public record RevenueAndExpenses(BigDecimal revenue, BigDecimal expenses) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * Position-report movements from grouped totals. A group before the start is dated the day before the year starts and
     * a group inside the year is dated its first day: the report rule only asks which side of the start a movement is on
     * (and whether it is after the as-at date, which the query has already excluded).
     */
    public static List<PositionReportRules.Move> positionMoves(List<Group> groups, LocalDate periodStart) {
        List<PositionReportRules.Move> moves = new ArrayList<>(groups.size());
        for (Group g : groups) {
            moves.add(new PositionReportRules.Move(g.accountId(), g.beforeStart() ? periodStart.minusDays(1) : periodStart,
                    nz(g.debit()), nz(g.credit())));
        }
        return moves;
    }

    /** VAT return lines from per-account totals. */
    public static List<VatReturnRules.Line> vatLines(Map<UUID, Sums> byAccount) {
        List<VatReturnRules.Line> lines = new ArrayList<>(byAccount.size());
        byAccount.forEach((id, s) -> lines.add(new VatReturnRules.Line(id, s.debit(), s.credit())));
        return lines;
    }

    /** Income-statement balances: each account's opening balance (when it has one) plus its movement in the period. */
    public static Map<UUID, BigDecimal> balances(Map<UUID, BigDecimal> openings, Map<UUID, Sums> movement) {
        Map<UUID, BigDecimal> balances = new HashMap<>();
        openings.forEach((id, ob) -> { if (ob != null && ob.signum() != 0) balances.put(id, ob); });
        movement.forEach((id, s) -> balances.merge(id, s.net(), BigDecimal::add));
        return balances;
    }

    /**
     * Revenue (credits less debits on income accounts) and expenses (debits less credits on expense accounts) for one
     * month, ignoring accounts that are not in {@code typeById} (inactive ones), never below zero.
     */
    public static RevenueAndExpenses revenueAndExpenses(Map<UUID, Sums> byAccount, Map<UUID, String> typeById) {
        BigDecimal revenue = BigDecimal.ZERO, expenses = BigDecimal.ZERO;
        for (Map.Entry<UUID, Sums> e : byAccount.entrySet()) {
            String type = typeById.get(e.getKey());
            if (type == null) continue;
            switch (type) {
                case "INCOME" -> revenue = revenue.add(e.getValue().credit().subtract(e.getValue().debit()));
                case "EXPENSE" -> expenses = expenses.add(e.getValue().debit().subtract(e.getValue().credit()));
                default -> { }
            }
        }
        return new RevenueAndExpenses(revenue.max(BigDecimal.ZERO), expenses.max(BigDecimal.ZERO));
    }
}
