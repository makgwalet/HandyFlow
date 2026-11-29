package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RevenueRulesTest {

    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static RevenueRules.Line line(String type, String amount) { return new RevenueRules.Line(type, bd(amount)); }
    private static BigDecimal sum(Map<String, BigDecimal> m) { return m.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add); }

    @Test void eachKindOfSaleHasItsIncomeAccount() {
        assertEquals("4010", RevenueRules.accountCode("PRODUCT"));
        assertEquals("4010", RevenueRules.accountCode("consumable"));
        assertEquals("4020", RevenueRules.accountCode("SERVICE"));
        assertEquals("4020", RevenueRules.accountCode("LABOUR"));
        assertEquals("4020", RevenueRules.accountCode("SUBSCRIPTION"));
        assertEquals("4030", RevenueRules.accountCode("RENTAL"));
        assertEquals("4000", RevenueRules.accountCode("PACKAGE"));
        assertEquals("4000", RevenueRules.accountCode("OTHER"));
        assertEquals("4000", RevenueRules.accountCode(null));
        assertEquals("4000", RevenueRules.accountCode("SOMETHING_NEW"));
    }

    @Test void aMixedInvoiceIsSplitByAccountAndAddsUp() {
        Map<String, BigDecimal> s = RevenueRules.split(bd("1000.00"),
                List.of(line("PRODUCT", "400.00"), line("SERVICE", "350.00"), line("PRODUCT", "100.00"), line(null, "150.00")));
        assertEquals(3, s.size());
        assertEquals(0, s.get("4010").compareTo(bd("500.00")));
        assertEquals(0, s.get("4020").compareTo(bd("350.00")));
        assertEquals(0, s.get("4000").compareTo(bd("150.00")));
        assertEquals(List.of("4000", "4010", "4020"), List.copyOf(s.keySet()));
    }

    @Test void zeroLinesAreSkipped() {
        Map<String, BigDecimal> s = RevenueRules.split(bd("100.00"), List.of(line("SERVICE", "100.00"), line(null, "0.00")));
        assertEquals(1, s.size());
    }

    @Test void aSplitThatDoesNotExplainTheSubtotalIsNotUsed() {
        assertTrue(RevenueRules.split(bd("1000.00"), List.of(line("PRODUCT", "999.99"))).isEmpty());
        assertTrue(RevenueRules.split(bd("1000.00"), List.of(line("PRODUCT", "1000.01"))).isEmpty());
        assertTrue(RevenueRules.split(bd("1000.00"), List.of()).isEmpty());
        assertTrue(RevenueRules.split(bd("1000.00"), null).isEmpty());
        assertTrue(RevenueRules.split(null, List.of(line("PRODUCT", "1.00"))).isEmpty());
        assertTrue(RevenueRules.split(bd("0.00"), List.of(line("PRODUCT", "0.00"))).isEmpty());
        assertTrue(RevenueRules.split(bd("100.00"), List.of(line("PRODUCT", "150.00"), line("SERVICE", "-50.00"))).isEmpty(), "a negative line is never trusted");
    }

    @Test void differentScalesOfTheSameAmountAgree() {
        assertEquals(1, RevenueRules.split(bd("100"), List.of(line("SERVICE", "100.00"))).size());
    }

    @Test void aCreditNoteIsSharedInTheInvoicesProportionsToTheCent() {
        Map<String, BigDecimal> basis = RevenueRules.split(bd("1000.00"), List.of(line("PRODUCT", "500.00"), line("SERVICE", "300.00"), line(null, "200.00")));
        Map<String, BigDecimal> a = RevenueRules.apportion(bd("100.00"), basis);
        assertEquals(0, a.get("4010").compareTo(bd("50.00")));
        assertEquals(0, a.get("4020").compareTo(bd("30.00")));
        assertEquals(0, a.get("4000").compareTo(bd("20.00")));
    }

    @Test void leftoverCentsAreHandedOutSoTheSharesAddUpExactly() {
        Map<String, BigDecimal> basis = RevenueRules.split(bd("30.00"), List.of(line("PRODUCT", "10.00"), line("SERVICE", "10.00"), line(null, "10.00")));
        Map<String, BigDecimal> a = RevenueRules.apportion(bd("100.00"), basis);
        assertEquals(0, sum(a).compareTo(bd("100.00")));
        assertEquals(3, a.size());
        Map<String, BigDecimal> one = RevenueRules.apportion(bd("0.01"), basis);
        assertEquals(0, sum(one).compareTo(bd("0.01")));
        assertEquals(1, one.size());
        assertTrue(one.containsKey("4000"), "ties go to the lower code");
    }

    @Test void theLeftoverCentGoesToTheLargestRemainderNotTheSmallest() {
        Map<String, BigDecimal> a = RevenueRules.apportion(bd("0.01"), Map.of("4010", bd("1.00"), "4020", bd("2.00")));
        assertEquals(1, a.size());
        assertTrue(a.containsKey("4020"), "two thirds of a cent beats one third");
    }

    @Test void sharesAlwaysAddUpForAwkwardAmounts() {
        Map<String, BigDecimal> basis = RevenueRules.split(bd("1234.57"), List.of(line("PRODUCT", "333.33"), line("SERVICE", "401.24"), line(null, "500.00")));
        for (int cents = 1; cents <= 123457; cents += 997) {
            BigDecimal amount = BigDecimal.valueOf(cents, 2);
            assertEquals(0, sum(RevenueRules.apportion(amount, basis)).compareTo(amount), "amount " + amount);
        }
    }

    @Test void nothingToShareOrNoBasisGivesNothing() {
        assertTrue(RevenueRules.apportion(bd("0.00"), Map.of("4000", bd("1.00"))).isEmpty());
        assertTrue(RevenueRules.apportion(bd("10.00"), Map.of()).isEmpty());
        assertTrue(RevenueRules.apportion(null, Map.of("4000", bd("1.00"))).isEmpty());
        assertTrue(RevenueRules.apportion(bd("-5.00"), Map.of("4000", bd("1.00"))).isEmpty());
    }
}
