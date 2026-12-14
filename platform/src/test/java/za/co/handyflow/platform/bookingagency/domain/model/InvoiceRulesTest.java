package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InvoiceRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    private static final BigDecimal TOTAL = new BigDecimal("2875.00");

    private String pay(String status, String paid, String amount, LocalDate date) {
        return InvoiceRules.paymentProblem(status, TOTAL, new BigDecimal(paid), new BigDecimal(amount), date, TODAY);
    }

    @Test
    void aSentInvoiceTakesAPaymentUpToItsBalance() {
        assertNull(pay("SENT", "0", "2875.00", TODAY));
        assertNull(pay("PARTIAL", "1000.00", "1875.00", TODAY.minusDays(3)));
        assertNull(pay("OVERDUE", "0", "100.00", TODAY));
    }

    @Test
    void draftPaidAndVoidInvoicesTakeNoPayment() {
        assertEquals("INVOICE_NOT_SENT", pay("DRAFT", "0", "100.00", TODAY));
        assertEquals("ALREADY_PAID", pay("PAID", "2875.00", "1.00", TODAY));
        assertEquals("INVOICE_VOID", pay("VOID", "0", "100.00", TODAY));
    }

    @Test
    void amountMustBePositiveAndNotMoreThanTheBalance() {
        assertEquals("AMOUNT_INVALID", pay("SENT", "0", "0.00", TODAY));
        assertEquals("AMOUNT_INVALID", pay("SENT", "0", "-5.00", TODAY));
        assertEquals("AMOUNT_INVALID", pay("SENT", "0", "10.001", TODAY));
        assertEquals("OVER_PAYMENT", pay("SENT", "0", "2875.01", TODAY));
        assertEquals("OVER_PAYMENT", pay("PARTIAL", "1000.00", "1875.01", TODAY));
    }

    @Test
    void paymentDateMustBeGivenAndNotInTheFuture() {
        assertEquals("PAID_DATE_REQUIRED", pay("SENT", "0", "100.00", null));
        assertEquals("PAID_DATE_IN_FUTURE", pay("SENT", "0", "100.00", TODAY.plusDays(1)));
    }

    @Test
    void onlyAnInvoiceWithNoMoneyCanBeVoided() {
        assertNull(InvoiceRules.voidProblem("DRAFT", BigDecimal.ZERO));
        assertNull(InvoiceRules.voidProblem("SENT", BigDecimal.ZERO));
        assertNull(InvoiceRules.voidProblem("OVERDUE", BigDecimal.ZERO));
        assertEquals("HAS_PAYMENTS", InvoiceRules.voidProblem("PARTIAL", new BigDecimal("10.00")));
        assertEquals("HAS_PAYMENTS", InvoiceRules.voidProblem("PAID", new BigDecimal("2875.00")));
        assertEquals("ALREADY_VOID", InvoiceRules.voidProblem("VOID", BigDecimal.ZERO));
    }

    @Test
    void statusAfterAPayment() {
        LocalDate future = TODAY.plusDays(5), past = TODAY.minusDays(5);
        assertEquals("PAID", InvoiceRules.statusAfterPayment(TOTAL, TOTAL, past, TODAY));
        assertEquals("PARTIAL", InvoiceRules.statusAfterPayment(TOTAL, new BigDecimal("100.00"), future, TODAY));
        assertEquals("OVERDUE", InvoiceRules.statusAfterPayment(TOTAL, new BigDecimal("100.00"), past, TODAY));
        assertEquals("PARTIAL", InvoiceRules.statusAfterPayment(TOTAL, new BigDecimal("100.00"), TODAY, TODAY));
    }

    @Test
    void ageingBuckets() {
        assertEquals("CURRENT", InvoiceRules.bucket(TODAY.plusDays(10), TODAY));
        assertEquals("CURRENT", InvoiceRules.bucket(TODAY, TODAY));
        assertEquals("D1_30", InvoiceRules.bucket(TODAY.minusDays(1), TODAY));
        assertEquals("D1_30", InvoiceRules.bucket(TODAY.minusDays(30), TODAY));
        assertEquals("D31_60", InvoiceRules.bucket(TODAY.minusDays(31), TODAY));
        assertEquals("D61_90", InvoiceRules.bucket(TODAY.minusDays(90), TODAY));
        assertEquals("D90_PLUS", InvoiceRules.bucket(TODAY.minusDays(91), TODAY));
        assertEquals(12, InvoiceRules.daysOverdue(TODAY.minusDays(12), TODAY));
    }

    @Test
    void everyProblemCodeHasWords() {
        for (String c : new String[]{"INVOICE_VOID", "INVOICE_NOT_SENT", "ALREADY_PAID", "AMOUNT_INVALID", "OVER_PAYMENT", "PAID_DATE_REQUIRED", "PAID_DATE_IN_FUTURE", "ALREADY_VOID", "HAS_PAYMENTS"}) {
            assertTrue(InvoiceRules.message(c, new BigDecimal("5.00")).length() > 10, c);
        }
        assertTrue(InvoiceRules.message("OVER_PAYMENT", new BigDecimal("5.00")).contains("R 5.00"));
    }

    @Test void aFullyCreditedInvoiceTakesNoPayment() {
        assertEquals("INVOICE_CREDITED", InvoiceRules.paymentProblem("CREDITED", new BigDecimal("0"), BigDecimal.ZERO, new BigDecimal("10"), java.time.LocalDate.of(2026, 12, 1), java.time.LocalDate.of(2026, 12, 2)));
        assertTrue(InvoiceRules.message("INVOICE_CREDITED", null).contains("credited"));
    }

    @Test void anInvoiceWithCreditNotesCannotBeVoided() {
        assertEquals("HAS_CREDITS", InvoiceRules.voidProblem("SENT", BigDecimal.ZERO, new BigDecimal("10")));
        assertNull(InvoiceRules.voidProblem("SENT", BigDecimal.ZERO, BigDecimal.ZERO));
        assertNull(InvoiceRules.voidProblem("SENT", BigDecimal.ZERO, null));
        assertEquals("HAS_PAYMENTS", InvoiceRules.voidProblem("PAID", new BigDecimal("5"), BigDecimal.ZERO));
        assertTrue(InvoiceRules.message("HAS_CREDITS", null).contains("credit"));
    }
}
