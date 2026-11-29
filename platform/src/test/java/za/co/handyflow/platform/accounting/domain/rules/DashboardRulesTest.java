package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DashboardRulesTest {

    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static DashboardRules.Acct a(String type, String opening, String debit, String credit) {
        return new DashboardRules.Acct(UUID.randomUUID(), type, n(opening), n(debit), n(credit));
    }

    @Test void aBalanceIsOpeningPlusDebitsMinusCredits() {
        assertEquals(0, n("70").compareTo(DashboardRules.balance(a("ASSET", "100", "50", "80"))));
        assertEquals(0, n("-30").compareTo(DashboardRules.balance(a("LIABILITY", "0", "0", "30"))));
    }

    @Test void profitIsIncomeLessExpensesAndALossStaysNegative() {
        assertEquals(0, n("600").compareTo(DashboardRules.netProfit(List.of(a("INCOME", "0", "0", "1000"), a("EXPENSE", "0", "400", "0")))));
        assertEquals(0, n("-250").compareTo(DashboardRules.netProfit(List.of(a("INCOME", "0", "0", "150"), a("EXPENSE", "0", "400", "0")))));
    }

    @Test void profitIgnoresBalanceSheetAccountsAndOpeningBalances() {
        assertEquals(0, n("100").compareTo(DashboardRules.netProfit(List.of(a("ASSET", "0", "999", "0"), a("INCOME", "5000", "0", "100")))));
    }

    @Test void creditNotesAndRefundsReduceIncome() {
        assertEquals(0, n("700").compareTo(DashboardRules.netProfit(List.of(a("INCOME", "0", "300", "1000")))));
    }

    @Test void vatPayableIsOutputLessInput() {
        // output 2100 is a credit balance (-150), input 1300 a debit balance (+40): R110 is owed
        assertEquals(0, n("110").compareTo(DashboardRules.vatPayable(n("-150"), n("40"))));
        assertEquals(0, n("-20").compareTo(DashboardRules.vatPayable(n("-10"), n("30"))), "a refund is due");
        assertEquals(0, BigDecimal.ZERO.compareTo(DashboardRules.vatPayable(null, null)));
    }

    @Test void receivableIsTheDebitBalance() {
        assertEquals(0, n("12.50").compareTo(DashboardRules.receivable(n("12.50"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(DashboardRules.receivable(null)));
    }
}
