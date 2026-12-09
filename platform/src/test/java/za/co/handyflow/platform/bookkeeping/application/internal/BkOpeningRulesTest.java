package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningRules.*;

class BkOpeningRulesTest {
    private static BigDecimal b(String s) { return s == null ? null : new BigDecimal(s); }
    private static Row r(String code, String d, String c) { return new Row(code, b(d), b(c)); }
    private static final Set<String> CODES = Set.of("1000", "1100", "2000", "3000");

    @Test void aBalancedTrialBalanceIsReady() {
        Result x = check(List.of(r("1000", "500.00", null), r("1100", "250", "0"), r("2000", null, "300.00"), r("3000", null, "450")), CODES);
        assertTrue(x.ready(), x.problems().toString());
        assertEquals(0, new BigDecimal("750.00").compareTo(x.totalDebit()));
        assertEquals(4, x.lines().size());
    }
    @Test void anUnbalancedOneReportsTheDifferenceAndIsNotReady() {
        Result x = check(List.of(r("1000", "500", null), r("2000", null, "400")), CODES);
        assertFalse(x.ready());
        assertEquals(0, new BigDecimal("100.00").compareTo(x.difference()));
        assertTrue(x.problems().get(0).contains("difference 100.00"));
    }
    @Test void zeroRowsAreSkippedAndCounted() {
        Result x = check(List.of(r("1000", "10", null), r("1100", "0", "0"), r("2000", null, "10")), CODES);
        assertTrue(x.ready());
        assertEquals(1, x.zeroRowsSkipped());
    }
    @Test void badRowsAreNamedByRow() {
        assertTrue(check(List.of(r("9999", "10", null)), CODES).problems().get(0).startsWith("Row 1: no account with code 9999"));
        assertTrue(check(List.of(r("1000", "-5", null)), CODES).problems().get(0).contains("cannot be negative"));
        assertTrue(check(List.of(r("1000", "5", "5")), CODES).problems().get(0).contains("both a debit and a credit"));
        assertTrue(check(List.of(r(" ", "5", null)), CODES).problems().get(0).contains("no account code"));
        assertTrue(check(List.of(r("1000", "1.234", null)), CODES).problems().get(0).contains("two decimals"));
        assertTrue(check(List.of(r("1000", "5", null), r("1000", "5", null)), CODES).problems().stream().anyMatch(p -> p.contains("more than once")));
    }
    @Test void nothingToPostIsNotReady() {
        assertFalse(check(List.of(), CODES).ready());
        assertFalse(check(List.of(r("1000", "0", "0")), CODES).ready());
    }
}
