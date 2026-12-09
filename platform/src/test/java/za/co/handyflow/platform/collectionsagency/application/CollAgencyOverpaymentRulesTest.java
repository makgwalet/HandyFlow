package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyOverpaymentRules;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyOverpaymentRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void paymentWithinTheBalanceHasNoExcess() {
        assertEquals(0, d("0").compareTo(CollAgencyOverpaymentRules.excess(d("500.00"), d("200.00"))));
        assertEquals(0, d("0").compareTo(CollAgencyOverpaymentRules.excess(d("500.00"), d("500.00"))));
    }

    @Test
    void excessIsTheAmountAboveTheBalance() {
        assertEquals(0, d("50.00").compareTo(CollAgencyOverpaymentRules.excess(d("500.00"), d("550.00"))));
        assertEquals(0, d("100.00").compareTo(CollAgencyOverpaymentRules.excess(d("0.00"), d("100.00"))));
    }

    @Test
    void reversalRestoresOnlyTheAppliedPart() {
        assertEquals(0, d("500.00").compareTo(CollAgencyOverpaymentRules.restoreToBalance(d("550.00"), d("50.00"))));
        assertEquals(0, d("200.00").compareTo(CollAgencyOverpaymentRules.restoreToBalance(d("200.00"), d("0"))));
        assertEquals(0, d("0").compareTo(CollAgencyOverpaymentRules.restoreToBalance(d("100.00"), d("100.00"))));
        assertEquals(0, d("200.00").compareTo(CollAgencyOverpaymentRules.restoreToBalance(d("200.00"), null)));
    }

    @Test
    void reversalTakesBackTheExcessFromTheAccount() {
        assertEquals(0, d("30.00").compareTo(CollAgencyOverpaymentRules.overpaidAfterReversal(d("80.00"), d("50.00"))));
        assertEquals(0, d("0").compareTo(CollAgencyOverpaymentRules.overpaidAfterReversal(d("20.00"), d("50.00"))));
    }
}
