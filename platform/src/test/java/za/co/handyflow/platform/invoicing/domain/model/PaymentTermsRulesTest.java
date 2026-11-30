package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.PaymentTermsRules.Terms;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PaymentTermsRulesTest {
    private static int days(String s) { return PaymentTermsRules.parse(s).days(); }

    @Test void plainAndNetFormsGiveTheDays() {
        assertEquals(30, days("30")); assertEquals(14, days("Net 14")); assertEquals(7, days("NET-7"));
        assertEquals(60, days("60 days")); assertEquals(45, days("Payment within 45 calendar days"));
    }

    @Test void aDepositPercentageIsNotTheDays() {
        Terms t = PaymentTermsRules.parse("50% deposit, balance 30 days");
        assertEquals(30, t.days()); assertTrue(t.understood());
        assertEquals(21, days("30% upfront, rest net 21 days after delivery"));
    }

    @Test void endOfMonthCountsFromTheMonthEnd() {
        Terms t = PaymentTermsRules.parse("30 days from end of month");
        assertTrue(t.afterMonthEnd()); assertEquals(30, t.days());
        assertEquals(LocalDate.of(2026, 12, 30), PaymentTermsRules.dueDate(t, LocalDate.of(2026, 11, 12)));
        assertEquals(LocalDate.of(2026, 11, 30), PaymentTermsRules.dueDate(PaymentTermsRules.parse("EOM"), LocalDate.of(2026, 11, 12)));
        assertEquals(LocalDate.of(2027, 2, 28), PaymentTermsRules.dueDate(PaymentTermsRules.parse("month end"), LocalDate.of(2027, 2, 1)));
    }

    @Test void dueOnReceiptIsZeroDays() {
        for (String s : new String[]{"COD", "Due on receipt", "Cash on delivery", "Immediate", "Pro forma"}) {
            Terms t = PaymentTermsRules.parse(s);
            assertEquals(0, t.days(), s); assertTrue(t.understood(), s);
        }
        assertEquals(LocalDate.of(2026, 11, 12), PaymentTermsRules.dueDate(PaymentTermsRules.parse("COD"), LocalDate.of(2026, 11, 12)));
    }

    @Test void unreadableTextFallsBackToThirtyAndSaysSo() {
        for (String s : new String[]{null, "", "  ", "EFT preferred", "400 days", "99999"}) {
            Terms t = PaymentTermsRules.parse(s);
            assertEquals(30, t.days(), String.valueOf(s)); assertFalse(t.understood(), String.valueOf(s));
        }
    }

    @Test void zeroDaysIsAllowed() {
        assertEquals(0, days("0")); assertTrue(PaymentTermsRules.parse("0").understood());
    }

    @Test void customerTermsAreCheckedBeforeSaving() {
        assertNull(PaymentTermsRules.problem(null));
        assertNull(PaymentTermsRules.problem("  "));
        assertNull(PaymentTermsRules.problem("14 days"));
        assertNull(PaymentTermsRules.problem("COD"));
        assertNotNull(PaymentTermsRules.problem("EFT preferred"));
        assertNotNull(PaymentTermsRules.problem("x".repeat(101)));
    }
}
