package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.StatementLedger.Kind;
import za.co.handyflow.platform.invoicing.application.internal.StatementLedger.Txn;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatementLedgerTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate day(int m, int dd) { return LocalDate.of(2026, m, dd); }

    private static final List<Txn> TXNS = List.of(
            new Txn(day(10, 5), Kind.PAYMENT, "RC-1", "Payment", null, d("500.00")),
            new Txn(day(10, 1), Kind.INVOICE, "INV-1", "Invoice", d("1000.00"), null),
            new Txn(day(10, 5), Kind.INVOICE, "INV-2", "Invoice", d("200.00"), null),
            new Txn(day(10, 9), Kind.CREDIT_NOTE, "CN-1", "Credit", null, d("100.00")));

    @Test void theBalanceRunsLineByLineInDateOrder() {
        var r = StatementLedger.build(TXNS, null, null);
        assertEquals(List.of("1000.00", "1200.00", "700.00", "600.00"), r.rows().stream().map(x -> x.balance().toPlainString()).toList());
        assertEquals(d("0.00"), r.opening());
        assertEquals(d("600.00"), r.closing());
    }

    @Test void onTheSameDayAnInvoiceComesBeforeThePaymentThatSettlesIt() {
        var r = StatementLedger.build(TXNS, null, null);
        assertEquals("INV-2", r.rows().get(1).ref());
        assertEquals("RC-1", r.rows().get(2).ref());
    }

    @Test void whatIsBeforeThePeriodFoldsIntoTheOpeningBalance() {
        var r = StatementLedger.build(TXNS, day(10, 5), null);
        assertEquals(d("1000.00"), r.opening());
        assertEquals(3, r.rows().size());
        assertEquals(d("1200.00"), r.rows().get(0).balance());
        assertEquals(d("600.00"), r.closing());
    }

    @Test void whatIsAfterThePeriodIsLeftOut() {
        var r = StatementLedger.build(TXNS, null, day(10, 5));
        assertEquals(3, r.rows().size());
        assertEquals(d("700.00"), r.closing());
    }

    @Test void aVoidedInvoiceNetsToNothing() {
        var r = StatementLedger.build(List.of(new Txn(day(10, 1), Kind.INVOICE, "INV-9", "Invoice", d("115.00"), null),
                new Txn(day(10, 2), Kind.VOID, "INV-9", "voided", null, d("115.00"))), null, null);
        assertEquals(d("0.00"), r.closing());
    }

    @Test void aRefundRaisesTheBalanceAgain() {
        var r = StatementLedger.build(List.of(new Txn(day(10, 1), Kind.PAYMENT, "RC-1", "Overpayment", null, d("300.00")),
                new Txn(day(10, 3), Kind.REFUND, "RF-1", "Refund", d("300.00"), null)), null, null);
        assertEquals(d("-300.00"), r.rows().get(0).balance());
        assertEquals(d("0.00"), r.closing());
    }

    @Test void emptyAndNullInputsGiveAnEmptyLedger() {
        assertEquals(0, StatementLedger.build(null, null, null).rows().size());
        assertEquals(d("0.00"), StatementLedger.build(List.of(), day(1, 1), day(12, 31)).closing());
    }

    @Test void theLedgerAgreesWithTheInvoicesLessCreditHeld() {
        assertTrue(StatementLedger.reconciles(d("600.00"), d("900.00"), d("300.00")));
        assertTrue(StatementLedger.reconciles(d("600.004"), d("600.00"), d("0")));
        assertFalse(StatementLedger.reconciles(d("600.00"), d("700.00"), d("0")));
    }
}
