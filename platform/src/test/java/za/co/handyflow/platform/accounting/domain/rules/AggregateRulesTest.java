package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Group;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The reports now take one total per account from the database instead of every journal line. These tests build the same
 * ledger both ways (the old per-line way, and grouped as the SQL groups it) and require identical reports.
 */
class AggregateRulesTest {

    private static final String[] TYPES = {"ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE"};
    private static final LocalDate START = LocalDate.of(2026, 3, 1), AS_AT = LocalDate.of(2026, 11, 30);

    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static void same(BigDecimal a, BigDecimal b, String what) { assertEquals(0, a.compareTo(b), what + ": " + a + " vs " + b); }

    record Line(UUID account, LocalDate date, BigDecimal debit, BigDecimal credit) {}

    private static List<Line> randomLines(Random r, List<UUID> accounts, int count) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID a = accounts.get(r.nextInt(accounts.size()));
            LocalDate d = LocalDate.of(2024, 1, 1).plusDays(r.nextInt(1000));        // before, inside and after the year
            BigDecimal amount = BigDecimal.valueOf(r.nextInt(500_000), 2);
            boolean debit = r.nextBoolean();
            lines.add(new Line(a, d, debit ? amount : BigDecimal.ZERO, debit ? BigDecimal.ZERO : amount));
        }
        return lines;
    }

    /** What the database does: for entries up to the as-at date, one total per account and per side of the year start. */
    private static List<Group> groupLikeSql(List<Line> lines) {
        Map<String, BigDecimal[]> sums = new LinkedHashMap<>();
        Map<String, Group> keys = new LinkedHashMap<>();
        for (Line l : lines) {
            if (l.date().isAfter(AS_AT)) continue;
            boolean before = l.date().isBefore(START);
            String k = l.account() + "/" + before;
            sums.computeIfAbsent(k, x -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
            sums.get(k)[0] = sums.get(k)[0].add(l.debit());
            sums.get(k)[1] = sums.get(k)[1].add(l.credit());
            keys.putIfAbsent(k, new Group(l.account(), before, null, null));
        }
        List<Group> out = new ArrayList<>();
        keys.forEach((k, g) -> out.add(new Group(g.accountId(), g.beforeStart(), sums.get(k)[0], sums.get(k)[1])));
        return out;
    }

    @Test void trialBalanceAndBalanceSheetAreTheSameFromGroupedTotals() {
        for (long seed = 1; seed <= 25; seed++) {
            Random r = new Random(seed);
            List<UUID> ids = new ArrayList<>();
            List<PositionReportRules.Acct> accounts = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                UUID id = new UUID(seed, i);
                ids.add(id);
                accounts.add(new PositionReportRules.Acct(id, String.format("%04d", 1000 + i * 100), "Account " + i, TYPES[i % 5],
                        i % 3 == 0 ? BigDecimal.valueOf(r.nextInt(100_000) - 50_000, 2) : null));
            }
            ids.add(new UUID(seed, 99));                                              // a line on an account that is not in the chart
            List<Line> lines = randomLines(r, ids, 400);

            List<PositionReportRules.Move> perLine = new ArrayList<>();
            for (Line l : lines) perLine.add(new PositionReportRules.Move(l.account(), l.date(), l.debit(), l.credit()));
            var expected = PositionReportRules.compute(accounts, perLine, START, AS_AT);
            var actual = PositionReportRules.compute(accounts, AggregateRules.positionMoves(groupLikeSql(lines), START), START, AS_AT);

            assertEquals(expected.rows().size(), actual.rows().size(), "seed " + seed);
            for (int i = 0; i < expected.rows().size(); i++) {
                var e = expected.rows().get(i); var a = actual.rows().get(i);
                assertEquals(e.code(), a.code()); assertEquals(e.name(), a.name()); assertEquals(e.type(), a.type());
                same(e.debit(), a.debit(), "debit " + e.code() + " seed " + seed);
                same(e.credit(), a.credit(), "credit " + e.code() + " seed " + seed);
            }
            same(expected.priorEarningsNet(), actual.priorEarningsNet(), "prior earnings seed " + seed);
            same(expected.currentEarningsNet(), actual.currentEarningsNet(), "current earnings seed " + seed);
            var tb = PositionReportRules.trialBalance(actual).stream().map(x -> x.debit().subtract(x.credit())).reduce(BigDecimal.ZERO, BigDecimal::add);
            var tbExpected = PositionReportRules.trialBalance(expected).stream().map(x -> x.debit().subtract(x.credit())).reduce(BigDecimal.ZERO, BigDecimal::add);
            same(tbExpected, tb, "trial balance difference seed " + seed);
        }
    }

    @Test void aMovementBeforeTheYearStartsStaysBeforeIt() {
        UUID income = UUID.randomUUID();
        var accounts = List.of(new PositionReportRules.Acct(income, "4000", "Sales", "INCOME", null));
        var moves = AggregateRules.positionMoves(List.of(new Group(income, true, BigDecimal.ZERO, n("100.00")),
                new Group(income, false, BigDecimal.ZERO, n("40.00"))), START);
        var p = PositionReportRules.compute(accounts, moves, START, AS_AT);
        same(n("-100.00"), p.priorEarningsNet(), "earlier years roll into retained earnings");
        same(n("-40.00"), p.currentEarningsNet(), "this year's income stays in the year");
    }

    @Test void vat201FiguresAreTheSameFromTotalsPerAccount() {
        for (long seed = 1; seed <= 25; seed++) {
            Random r = new Random(seed);
            UUID out = new UUID(seed, 1), in = new UUID(seed, 2), other = new UUID(seed, 3);
            var accounts = List.of(new VatReturnRules.Acct(out, "2100", "LIABILITY", "VAT"),
                    new VatReturnRules.Acct(in, "1400", "ASSET", "VAT"), new VatReturnRules.Acct(other, "4000", "INCOME", null));
            List<Line> lines = randomLines(r, List.of(out, in, other), 200);
            List<VatReturnRules.Line> perLine = lines.stream().map(l -> new VatReturnRules.Line(l.account(), l.debit(), l.credit())).toList();
            Map<UUID, Sums> byAccount = new LinkedHashMap<>();
            for (Line l : lines) byAccount.merge(l.account(), new Sums(l.debit(), l.credit()),
                    (x, y) -> new Sums(x.debit().add(y.debit()), x.credit().add(y.credit())));
            var e = VatReturnRules.compute(accounts, perLine);
            var a = VatReturnRules.compute(accounts, AggregateRules.vatLines(byAccount));
            same(e.outputVat(), a.outputVat(), "output seed " + seed);
            same(e.inputVat(), a.inputVat(), "input seed " + seed);
            same(e.netVatPayable(), a.netVatPayable(), "net seed " + seed);
            assertTrue(e.outputVat().signum() != 0, "the fixture must exercise output VAT (seed " + seed + ")");
            assertTrue(e.inputVat().signum() != 0, "the fixture must exercise input VAT (seed " + seed + ")");
        }
    }

    @Test void incomeStatementBalancesAddTheOpeningBalanceToTheMovement() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        Map<UUID, BigDecimal> openings = new HashMap<>();
        openings.put(a, n("100.00")); openings.put(b, BigDecimal.ZERO); openings.put(c, null);
        Map<UUID, Sums> movement = new HashMap<>();
        movement.put(a, new Sums(n("10.00"), n("35.00")));
        movement.put(b, new Sums(n("5.00"), BigDecimal.ZERO));
        var balances = AggregateRules.balances(openings, movement);
        same(n("75.00"), balances.get(a), "opening 100 plus net -25");
        same(n("5.00"), balances.get(b), "no opening, net 5");
        assertFalse(balances.containsKey(c));
    }

    @Test void monthlyRevenueAndExpensesAreCountedByAccountType() {
        UUID inc = UUID.randomUUID(), exp = UUID.randomUUID(), asset = UUID.randomUUID(), gone = UUID.randomUUID();
        Map<UUID, String> types = Map.of(inc, "INCOME", exp, "EXPENSE", asset, "ASSET");
        Map<UUID, Sums> month = new HashMap<>();
        month.put(inc, new Sums(n("20.00"), n("1020.00")));     // 1000 revenue
        month.put(exp, new Sums(n("300.00"), n("50.00")));      // 250 expenses
        month.put(asset, new Sums(n("9999.00"), BigDecimal.ZERO));
        month.put(gone, new Sums(n("5.00"), n("500.00")));      // not in the active chart: ignored
        var f = AggregateRules.revenueAndExpenses(month, types);
        same(n("1000.00"), f.revenue(), "revenue");
        same(n("250.00"), f.expenses(), "expenses");
    }

    @Test void aMonthWithNegativeRevenueOrExpensesShowsZero() {
        UUID inc = UUID.randomUUID(), exp = UUID.randomUUID();
        var f = AggregateRules.revenueAndExpenses(Map.of(inc, new Sums(n("50.00"), BigDecimal.ZERO), exp, new Sums(BigDecimal.ZERO, n("10.00"))),
                Map.of(inc, "INCOME", exp, "EXPENSE"));
        same(BigDecimal.ZERO, f.revenue(), "revenue floor");
        same(BigDecimal.ZERO, f.expenses(), "expense floor");
        var none = AggregateRules.revenueAndExpenses(Map.of(), Map.of());
        same(BigDecimal.ZERO, none.revenue(), "empty month");
    }

    @Test void nullTotalsCountAsZero() {
        assertEquals(0, new Sums(null, null).net().signum());
    }
}
