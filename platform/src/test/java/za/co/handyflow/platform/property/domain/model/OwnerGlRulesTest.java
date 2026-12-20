package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.property.domain.model.OwnerGlRules.Codes;
import za.co.handyflow.platform.property.domain.model.PropertyGlRules.Line;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OwnerGlRulesTest {
    private static final Codes C = new Codes("2400", "4100", "1350", "2200", "4000");
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static BigDecimal sum(List<Line> l, String acct, boolean debit) {
        return l.stream().filter(x -> x.account().equals(acct) && x.debit() == debit).map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test void issueBalancesAndMovesTheRightAmounts() {
        // collected 10 000, commission 800 + VAT 120, costs 1 150
        List<Line> l = OwnerGlRules.issueLines(d("10000.00"), d("800.00"), d("120.00"), d("1150.00"), C);
        assertTrue(OwnerGlRules.balanced(l));
        assertEquals(0, d("10000.00").compareTo(sum(l, "4000", true)));      // rent income reduced
        assertEquals(0, d("10000.00").compareTo(sum(l, "2400", false)));     // owners payable credited with the rent
        assertEquals(0, d("800.00").compareTo(sum(l, "4100", false)));       // commission income
        assertEquals(0, d("120.00").compareTo(sum(l, "2200", false)));       // VAT on commission
        assertEquals(0, d("1150.00").compareTo(sum(l, "1350", false)));      // costs recovered
        assertEquals(0, d("2070.00").compareTo(sum(l, "2400", true)));       // commission + VAT + costs taken from the owner
    }

    @Test void netOnOwnersPayableIsWhatTheOwnerIsOwed() {
        List<Line> l = OwnerGlRules.issueLines(d("10000.00"), d("800.00"), d("120.00"), d("1150.00"), C);
        BigDecimal net = sum(l, "2400", false).subtract(sum(l, "2400", true));
        assertEquals(0, d("7930.00").compareTo(net));   // 10000 - 920 - 1150
    }

    @Test void nothingCollectedStillPostsTheCosts() {
        List<Line> l = OwnerGlRules.issueLines(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, d("500.00"), C);
        assertEquals(2, l.size());
        assertTrue(OwnerGlRules.balanced(l));
    }

    @Test void emptyStatementPostsNothing() {
        assertTrue(OwnerGlRules.issueLines(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, C).isEmpty());
        assertTrue(OwnerGlRules.paidLines(BigDecimal.ZERO, C).isEmpty());
    }

    @Test void commissionWithoutVat() {
        List<Line> l = OwnerGlRules.issueLines(d("5000.00"), d("400.00"), BigDecimal.ZERO, BigDecimal.ZERO, C);
        assertTrue(OwnerGlRules.balanced(l));
        assertEquals(0, sum(l, "2200", false).signum());
    }

    @Test void paidMovesThePayoutToTheBank() {
        List<Line> l = OwnerGlRules.paidLines(d("7000.00"), C);
        assertEquals(2, l.size());
        assertTrue(OwnerGlRules.balanced(l));
        assertEquals(0, d("7000.00").compareTo(sum(l, "2400", true)));
        assertEquals(0, d("7000.00").compareTo(sum(l, PropertyGlRules.BANK, false)));
    }

    @Test void negativeNumbersNeverMakeALine() {
        assertTrue(OwnerGlRules.issueLines(d("-5"), d("-1"), d("-1"), d("-1"), C).isEmpty());
    }

    @Test void missingAccountsAreSaidPlainly() {
        assertNull(OwnerGlRules.problem(C));
        assertNotNull(OwnerGlRules.problem(new Codes(null, "4100", "1350", "2200", "4000")));
        assertNotNull(OwnerGlRules.problem(new Codes("2400", " ", "1350", "2200", "4000")));
        assertNotNull(OwnerGlRules.problem(new Codes("2400", "4100", "1350", "", "4000")));
    }
}
