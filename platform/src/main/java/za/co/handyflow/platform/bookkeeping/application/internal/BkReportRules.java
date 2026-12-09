package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure arithmetic for a client's trial balance, profit and loss and balance sheet, from the totals of posted journals. No tax, no accruals, no
 * classification beyond the account type, and no claim to follow any reporting standard. The caller supplies, for each account, what posted journals put on
 * it up to the report date (for the trial balance and balance sheet) and what they put on it inside the period excluding year end closing journals (for the
 * profit and loss, so a closed year still shows what it earned).
 */
public final class BkReportRules {
    private BkReportRules() {}

    public record Account(String code, String name, String type, BigDecimal cumDebit, BigDecimal cumCredit, BigDecimal periodDebit, BigDecimal periodCredit) {}

    public record TbRow(String code, String name, BigDecimal debit, BigDecimal credit) {}
    public record Line(String code, String name, BigDecimal amount) {}
    public record Section(List<Line> lines, BigDecimal total) {}
    public record Trial(List<TbRow> rows, BigDecimal totalDebit, BigDecimal totalCredit, boolean balanced) {}
    public record Pnl(Section revenue, Section expenses, BigDecimal netProfit) {}
    public record Sheet(Section assets, Section liabilities, Section equity, BigDecimal unclosedProfit, BigDecimal totalEquityAndLiabilities, boolean balanced) {}
    public record Report(Trial trial, Pnl pnl, Sheet sheet) {}

    /** "Income" and the like are read as Revenue, as the chart import does; null when the type is not one of the five. */
    static String type(String raw) { return BkChartRules.normaliseType(raw); }

    public static Report build(List<Account> accounts) {
        List<TbRow> tb = new ArrayList<>();
        BigDecimal td = BigDecimal.ZERO, tc = BigDecimal.ZERO;
        List<Line> rev = new ArrayList<>(), exp = new ArrayList<>(), assets = new ArrayList<>(), liabs = new ArrayList<>(), eq = new ArrayList<>();
        BigDecimal unclosedNet = BigDecimal.ZERO; // debit minus credit of revenue and expense accounts as they stand at the report date
        for (Account a : accounts) {
            BigDecimal net = a.cumDebit().subtract(a.cumCredit());
            String t = type(a.type());
            if (net.signum() != 0) {
                BigDecimal d = net.signum() > 0 ? net : BigDecimal.ZERO, c = net.signum() < 0 ? net.negate() : BigDecimal.ZERO;
                tb.add(new TbRow(a.code(), a.name(), d, c));
                td = td.add(d); tc = tc.add(c);
                if ("ASSET".equals(t)) assets.add(new Line(a.code(), a.name(), net));
                else if ("LIABILITY".equals(t)) liabs.add(new Line(a.code(), a.name(), net.negate()));
                else if ("EQUITY".equals(t)) eq.add(new Line(a.code(), a.name(), net.negate()));
                else unclosedNet = unclosedNet.add(net);
            }
            BigDecimal pnet = a.periodDebit().subtract(a.periodCredit());
            if (pnet.signum() != 0) {
                if ("REVENUE".equals(t)) rev.add(new Line(a.code(), a.name(), pnet.negate()));
                else if ("EXPENSE".equals(t)) exp.add(new Line(a.code(), a.name(), pnet));
            }
        }
        Section revenue = section(rev), expenses = section(exp);
        Pnl pnl = new Pnl(revenue, expenses, revenue.total().subtract(expenses.total()));
        Section sa = section(assets), sl = section(liabs), se = section(eq);
        BigDecimal unclosedProfit = unclosedNet.negate();
        BigDecimal right = sl.total().add(se.total()).add(unclosedProfit);
        return new Report(new Trial(tb, td, tc, td.compareTo(tc) == 0), pnl, new Sheet(sa, sl, se, unclosedProfit, right, sa.total().compareTo(right) == 0));
    }

    private static Section section(List<Line> lines) {
        BigDecimal total = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Section(lines, total);
    }
}
