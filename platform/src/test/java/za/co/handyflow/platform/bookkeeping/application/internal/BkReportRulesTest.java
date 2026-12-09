package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReportRules.Account;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BkReportRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final BigDecimal Z = BigDecimal.ZERO;
    private static Account acc(String code, String type, String cumD, String cumC, String perD, String perC) {
        return new Account(code, "Acc " + code, type, d(cumD), d(cumC), d(perD), d(perC));
    }

    // Owner puts in 5000 (bank/equity), sells for 1000 cash, pays rent 300 cash, still open (not closed to retained earnings).
    private static List<Account> open() {
        return List.of(acc("1000", "ASSET", "6000", "300", "0", "0"), acc("3000", "EQUITY", "0", "5000", "0", "0"),
                acc("4000", "REVENUE", "0", "1000", "0", "1000"), acc("6000", "EXPENSE", "300", "0", "300", "0"));
    }

    @Test void trialBalanceBalancesAndPutsEachAccountOnOneSide() {
        var t = BkReportRules.build(open()).trial();
        assertTrue(t.balanced());
        assertEquals(d("6000"), t.totalDebit());
        assertEquals(d("6000"), t.totalCredit());
        assertEquals(4, t.rows().size());
        assertEquals(d("5700"), t.rows().get(0).debit());
        assertEquals(Z, t.rows().get(0).credit());
    }
    @Test void profitAndLossIsRevenueLessExpenses() {
        var p = BkReportRules.build(open()).pnl();
        assertEquals(d("1000"), p.revenue().total());
        assertEquals(d("300"), p.expenses().total());
        assertEquals(d("700"), p.netProfit());
    }
    @Test void anUnclosedProfitKeepsTheBalanceSheetBalanced() {
        var s = BkReportRules.build(open()).sheet();
        assertEquals(d("5700"), s.assets().total());
        assertEquals(d("5000"), s.equity().total());
        assertEquals(d("700"), s.unclosedProfit());
        assertEquals(d("5700"), s.totalEquityAndLiabilities());
        assertTrue(s.balanced());
    }
    @Test void afterAYearEndCloseTheProfitSitsInEquityAndTheProfitAndLossStillShowsTheYear() {
        // Closing journal: debit revenue 1000, credit expense 300, credit retained earnings 700. Cumulative revenue/expense are nil; the period figures exclude the close.
        var r = BkReportRules.build(List.of(acc("1000", "ASSET", "6000", "300", "0", "0"), acc("3000", "EQUITY", "0", "5000", "0", "0"),
                acc("3100", "EQUITY", "0", "700", "0", "0"), acc("4000", "REVENUE", "1000", "1000", "0", "1000"), acc("6000", "EXPENSE", "300", "300", "300", "0")));
        assertEquals(d("700"), r.pnl().netProfit());
        assertEquals(Z, r.sheet().unclosedProfit());
        assertEquals(d("5700"), r.sheet().equity().total());
        assertTrue(r.sheet().balanced());
        assertTrue(r.trial().balanced());
    }
    @Test void aLossIsNegative() {
        var r = BkReportRules.build(List.of(acc("1000", "ASSET", "0", "500", "0", "0"), acc("4000", "REVENUE", "0", "100", "0", "100"), acc("6000", "EXPENSE", "600", "0", "600", "0")));
        assertEquals(d("-500"), r.pnl().netProfit());
        assertEquals(d("-500"), r.sheet().unclosedProfit());
    }
    @Test void liabilitiesAreShownAsPositiveAmounts() {
        var s = BkReportRules.build(List.of(acc("1000", "ASSET", "800", "0", "0", "0"), acc("2000", "LIABILITY", "0", "800", "0", "0"))).sheet();
        assertEquals(d("800"), s.liabilities().total());
        assertTrue(s.balanced());
    }
    @Test void accountsThatNetToNilAreLeftOut() {
        var t = BkReportRules.build(List.of(acc("1000", "ASSET", "100", "100", "0", "0"), acc("4000", "REVENUE", "0", "0", "0", "0"))).trial();
        assertTrue(t.rows().isEmpty());
        assertTrue(t.balanced());
    }
    @Test void anOldIncomeTypeIsReadAsRevenue() {
        var p = BkReportRules.build(List.of(acc("4000", "INCOME", "0", "400", "0", "400"))).pnl();
        assertEquals(d("400"), p.revenue().total());
    }
    @Test void nothingAtAllGivesAnEmptyBalancedReport() {
        var r = BkReportRules.build(List.of());
        assertTrue(r.trial().balanced());
        assertTrue(r.sheet().balanced());
        assertEquals(Z, r.pnl().netProfit());
    }
}
