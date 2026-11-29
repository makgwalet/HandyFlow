package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BankStatementRulesTest {

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void aBlankBalanceIsNoBalance() {
        for (String s : new String[]{null, "", "   "}) {
            var c = BankStatementRules.parseBalance(s);
            assertNull(c.value());
            assertNull(c.problem());
        }
    }

    @Test void readsPlainAndRandPrefixedAndNegativeBalances() {
        assertEquals(bd("1234.56"), BankStatementRules.parseBalance("1234.56").value());
        assertEquals(bd("1234.56"), BankStatementRules.parseBalance(" R 1234.56 ").value());
        assertEquals(bd("-50.00"), BankStatementRules.parseBalance("-50.00").value());
        assertEquals(0, BankStatementRules.parseBalance("100.100").value().compareTo(bd("100.10")));
    }

    @Test void saysWhyABalanceCannotBeRead() {
        assertTrue(BankStatementRules.parseBalance("abc").problem().contains("not a number"));
        assertTrue(BankStatementRules.parseBalance("1.234").problem().contains("2 decimal"));
        assertTrue(BankStatementRules.parseBalance("99999999999999.00").problem().contains("too large"));
    }

    @Test void equalBalancesAgreeWhateverTheScale() {
        assertNull(BankStatementRules.mismatch(2, bd("100.0"), bd("100.00")));
        assertNull(BankStatementRules.mismatch(2, null, bd("100.00")));
        assertNull(BankStatementRules.mismatch(2, bd("100.00"), null));
    }

    @Test void aDifferenceNamesTheRowBothAmountsAndTheDirection() {
        String m = BankStatementRules.mismatch(7, bd("1500.00"), bd("1450.00"));
        assertTrue(m.startsWith("Row 7:"));
        assertTrue(m.contains("1500.00") && m.contains("1450.00") && m.contains("50.00 higher"));
        assertTrue(BankStatementRules.mismatch(7, bd("1400.00"), bd("1450.00")).contains("50.00 lower"));
        assertNotNull(BankStatementRules.mismatch(7, bd("100.00"), bd("100.01")));
    }

    @Test void onlyTheFirstTenDifferencesAreListedAndTheRestCounted() {
        List<String> many = new ArrayList<>();
        for (int i = 1; i <= 10; i++) many.add("d" + i);
        assertEquals(10, BankStatementRules.listed(many).size());
        many.add("d11"); many.add("d12");
        List<String> shown = BankStatementRules.listed(many);
        assertEquals(11, shown.size());
        assertEquals("d10", shown.get(9));
        assertTrue(shown.get(10).startsWith("and 2 more"));
    }
    private static BankStatementRules.ChainRow row(int n, String amount, String balance) { return new BankStatementRules.ChainRow(n, bd(amount), bd(balance)); }

    @Test void aStatementThatRunsStraightThroughHasNoBreaksOldestFirst() {
        assertTrue(BankStatementRules.continuityBreaks(List.of(row(2, "100.00", "1100.00"), row(3, "-40.00", "1060.00"), row(4, "10.00", "1070.00"))).isEmpty());
    }

    @Test void aNewestFirstFileIsReadTheOtherWay() {
        assertTrue(BankStatementRules.continuityBreaks(List.of(row(2, "10.00", "1070.00"), row(3, "-40.00", "1060.00"), row(4, "100.00", "1100.00"))).isEmpty());
    }

    @Test void aMissingLineIsReportedWithTheRowAndTheNumbers() {
        // 1100 then +10 should be 1110, but the bank says 1070: a -40 line is missing
        var b = BankStatementRules.continuityBreaks(List.of(row(2, "100.00", "1100.00"), row(3, "10.00", "1070.00")));
        assertEquals(1, b.size());
        assertTrue(b.get(0).startsWith("Row 3:"));
        assertTrue(b.get(0).contains("1110.00"));
        assertTrue(b.get(0).contains("1070.00"));
    }

    @Test void oneOrNoRowsCannotBreak() {
        assertTrue(BankStatementRules.continuityBreaks(List.of()).isEmpty());
        assertTrue(BankStatementRules.continuityBreaks(List.of(row(2, "5.00", "5.00"))).isEmpty());
    }

    @Test void theStatementBalanceIsTheBanksOwnFigureWhenThereIsOne() {
        assertEquals(bd("500.00"), BankStatementRules.statementBalance(bd("500.00"), bd("480.00")));
        assertEquals(bd("480.00"), BankStatementRules.statementBalance(null, bd("480.00")));
        assertEquals(BigDecimal.ZERO, BankStatementRules.statementBalance(null, null));
    }
}
