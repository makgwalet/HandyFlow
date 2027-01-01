package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Quote, receipt and statement wording and sums. (Invoice and credit note have their own test classes.) */
class DocumentModelsTest {

    private static final String NB = " ";
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static TenantDetails tenant(String vat) {
        return new TenantDetails(UUID.randomUUID(), "Mokoena Plumbing", "m", vat, "011 555 0142", "sales@mokoena.example",
                Map.of("street", "1 Main Rd", "city", "Cape Town"), null, null, null, null, "Net 30.", null, null, null);
    }

    private static final List<InvoiceFacts.Item> ITEMS =
            List.of(new InvoiceFacts.Item("Geyser", "each", d("1"), d("8950"), d("15"), d("8950.00"), d("1342.50")));

    private static QuoteDocumentModel.Facts quote(boolean draft) {
        return new QuoteDocumentModel.Facts(null, "Q-9", draft, "Bathroom", null,
                d("8950.00"), d("1342.50"), d("10292.50"), "Walk In Wendy", null, null, ITEMS);
    }

    // ── quote ──
    @Test void quoteSaysItsRealExpiryNotCreatedPlus30() {
        var m = QuoteDocumentModel.build(quote(false), tenant("4123456789"), null,
                LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 20));
        assertEquals("QUOTATION", m.heading());
        assertEquals("20 November 2026", m.dateText());
        assertEquals("20 December 2026", m.validUntilText());
        assertEquals("R" + NB + "10" + NB + "292.50", m.totalText());
        assertEquals("Quote total (ZAR)", m.totalLabel());
        var usd = za.co.handyflow.platform.shared.document.DocumentFormat.inCurrency("USD", () -> QuoteDocumentModel.build(quote(false), tenant(null), null, LocalDate.of(2026, 11, 20), null));
        assertEquals("Quote total (USD)", usd.totalLabel());
        assertTrue(m.showVat());
        assertTrue(m.hasContactEmail());
        assertTrue(m.hasTerms());
    }

    @Test void unsentDraftQuoteDoesNotInventAValidUntilDate() {
        var m = QuoteDocumentModel.build(quote(true), tenant(null), null, LocalDate.of(2026, 11, 20), null);
        assertEquals("DRAFT QUOTATION", m.heading());
        assertEquals("30 days from the date it is sent", m.validUntilText());
    }

    // ── receipt ──
    private static InvoiceFacts invoice(String total, String paid, String credited, String balance) {
        return new InvoiceFacts(null, "INV-7", InvoiceStatus.PARTIALLY_PAID, null, null, d("100"), d("15"), d(total),
                d(paid), d(credited), d("0"), d(balance), "Walk In Wendy", null, null, ITEMS);
    }

    @Test void receiptShowsWhatWasReceivedAndWhatIsStillOwed() {
        var m = ReceiptDocumentModel.build(invoice("115.00", "50.00", "0", "65.00"), tenant(null), null,
                d("50.00"), LocalDate.of(2026, 11, 25), "EFT", "REF-1");
        assertEquals("R" + NB + "50.00", m.amountReceived());
        assertEquals("R" + NB + "65.00", m.balanceText());
        assertFalse(m.settled());
        assertEquals(List.of("Invoice", "Payment method", "Reference"), m.detailRows().stream().map(r -> r.label()).toList());
        assertEquals("Walk In Wendy", m.customer().name());
    }

    @Test void receiptBalanceAccountsForCreditNotesNotJustPayments() {
        var m = ReceiptDocumentModel.build(invoice("115.00", "50.00", "65.00", "0"), tenant(null), null,
                d("50.00"), LocalDate.of(2026, 11, 25), null, null);
        assertTrue(m.settled());
        assertEquals("R" + NB + "0.00", m.balanceText());
        assertEquals("Not specified", m.detailRows().get(1).value());
        assertTrue(m.summaryRows().stream().anyMatch(r -> r.label().equals("Credit notes")));
    }

    // ── statement ──
    private static StatementDocumentModel.Facts statement(List<StatementDocumentModel.LineFacts> lines) {
        return new StatementDocumentModel.Facts("Thandeka CC", "ap@t.example", LocalDate.of(2026, 10, 1), null,
                d("0"), d("100"), d("0"), d("0"), d("0"), d("500"), d("300"), d("100"), d("100"), lines);
    }

    @Test void statementFlagsOverdueBucketsAndRowsAndEstimatedDueDates() {
        var lines = List.of(
                new StatementDocumentModel.LineFacts("INV-1", LocalDate.of(2026, 10, 2), LocalDate.of(2026, 11, 1), false, 20,
                        d("200"), d("100"), d("0"), d("100")),
                new StatementDocumentModel.LineFacts("INV-2", LocalDate.of(2026, 10, 3), LocalDate.of(2026, 11, 2), true, 0,
                        d("300"), d("300"), d("0"), d("0")));
        var m = StatementDocumentModel.build(statement(lines), tenant(null), LocalDate.of(2026, 11, 26));
        assertEquals("1 Oct 2026 – present", m.periodText());
        assertFalse(m.buckets().get(0).warn());          // current is never a warning
        assertTrue(m.buckets().get(1).warn());           // 1-30 days holds R100
        assertFalse(m.buckets().get(2).warn());          // empty overdue bucket
        assertTrue(m.entries().get(0).warn());
        assertFalse(m.entries().get(1).warn());
        assertEquals("2 Nov 2026 (est.)", m.entries().get(1).due());
        assertTrue(m.anyEstimatedDueDate());
        assertEquals("R" + NB + "100.00", m.totalOutstanding());
    }

    @Test void statementWithNoInvoicesSaysSoAndNeedsNoCustomerEmail() {
        var s = new StatementDocumentModel.Facts("X", null, null, null, d("0"), d("0"), d("0"), d("0"), d("0"),
                d("0"), d("0"), d("0"), d("0"), List.of());
        var m = StatementDocumentModel.build(s, tenant(null), LocalDate.of(2026, 11, 26));
        assertFalse(m.hasEntries());
        assertEquals("All time – present", m.periodText());
        assertTrue(m.customer().lines().isEmpty());
        assertFalse(m.anyEstimatedDueDate());
    }

    @Test void theStatementPrintsAccountActivityWithARunningBalance() {
        var rows = List.of(
                new StatementDocumentModel.LedgerRowFacts(LocalDate.of(2026, 10, 2), "Invoice", "INV-1", "Site fee", d("1150.00"), d("0"), d("1150.00")),
                new StatementDocumentModel.LedgerRowFacts(LocalDate.of(2026, 10, 9), "Payment", "RC-1", "Payment received (EFT)", d("0"), d("500.00"), d("650.00")));
        var f = statement(List.of());
        var s = new StatementDocumentModel.Facts(f.customerName(), f.customerEmail(), f.from(), f.to(), f.current(), f.d1to30(), f.d31to60(), f.d61to90(), f.d90plus(),
                f.billed(), f.paid(), f.credited(), f.outstanding(), f.lines(),
                new StatementDocumentModel.LedgerFacts(d("200.00"), rows, d("650.00"), true));
        var m = StatementDocumentModel.build(s, tenant(null), LocalDate.of(2026, 11, 26));
        assertTrue(m.hasActivity());
        assertEquals("R 200.00".replace(' ', '\u00A0'), m.ledgerOpening().replace(' ', '\u00A0'));
        assertEquals(2, m.activity().size());
        assertEquals("", m.activity().get(0).credit());
        assertEquals("", m.activity().get(1).debit());
        assertTrue(m.activity().get(1).balance().endsWith("650.00"));
        assertFalse(m.hasLedgerNote());
    }

    @Test void aLedgerThatDoesNotAgreeWithTheInvoicesSaysSo() {
        var f = statement(List.of());
        var s = new StatementDocumentModel.Facts(f.customerName(), f.customerEmail(), null, null, f.current(), f.d1to30(), f.d31to60(), f.d61to90(), f.d90plus(),
                f.billed(), f.paid(), f.credited(), f.outstanding(), f.lines(),
                new StatementDocumentModel.LedgerFacts(d("0"), List.of(), d("0"), false));
        var m = StatementDocumentModel.build(s, tenant(null), LocalDate.of(2026, 11, 26));
        assertTrue(m.hasLedgerNote());
        assertNull(m.ledgerOpening());
        assertFalse(statementWithoutLedger().hasActivity());
    }

    private StatementDocumentModel statementWithoutLedger() {
        return StatementDocumentModel.build(statement(List.of()), tenant(null), LocalDate.of(2026, 11, 26));
    }
}
