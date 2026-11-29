package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * The dashboard's headline figures read from the ledger (audit section 6: the dashboard summed invoices and clamped
 * profit). Every balance is debit minus credit. Pure.
 */
public final class DashboardRules {

    private DashboardRules() {}

    /** An account's figures: its type, its opening balance, and the debits and credits posted in the period asked for. */
    public record Acct(UUID id, String type, BigDecimal opening, BigDecimal debit, BigDecimal credit) {}

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** Opening balance plus debits minus credits: what a balance-sheet account holds. */
    public static BigDecimal balance(Acct a) {
        return nz(a.opening()).add(nz(a.debit())).subtract(nz(a.credit()));
    }

    /**
     * Profit for the figures given: income (credits less debits) minus expenses (debits less credits). Negative is a loss,
     * and it is shown as one, not floored at nothing. Opening balances of P&L accounts are not part of this year's profit.
     */
    public static BigDecimal netProfit(List<Acct> accounts) {
        BigDecimal profit = BigDecimal.ZERO;
        for (Acct a : accounts) {
            BigDecimal net = nz(a.credit()).subtract(nz(a.debit()));
            // income carries a credit balance (net positive), an expense a debit balance (net negative): both add to profit
            if ("INCOME".equals(a.type()) || "EXPENSE".equals(a.type())) profit = profit.add(net);
        }
        return profit;
    }

    /** VAT owed to SARS: output VAT (a credit balance) less input VAT (a debit balance). Negative means a refund is due. */
    public static BigDecimal vatPayable(BigDecimal outputBalance, BigDecimal inputBalance) {
        return nz(inputBalance).add(nz(outputBalance)).negate();
    }

    /** What customers owe: the receivable account's debit balance. */
    public static BigDecimal receivable(BigDecimal receivableBalance) {
        return nz(receivableBalance);
    }
}
