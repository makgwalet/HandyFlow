package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyDocumentModel.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AgencyDocumentModelTest {

    private static Supplier agency(String vat) {
        return new Supplier("Bright Bookings", "2019/123", "hi@bright.co.za", "011 555 0100", "1 Main Rd\nSandton", vat, "FNB", "Bright Bookings (Pty) Ltd", "62012345678", "250655", "Pay within 7 days.");
    }
    private static final Customer GLOW = new Customer("Glow Salon", "Lerato", "lerato@glow.co.za", null);

    private static InvoiceFacts facts(String vat, String status, String paid) {
        return new InvoiceFacts("INV-7", "Monthly retainer", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                new BigDecimal("2500.00"), new BigDecimal(vat), new BigDecimal(vat).add(new BigDecimal("2500.00")), new BigDecimal(paid), status, null);
    }

    @Test void taxInvoiceOnlyWhenVatNumberAndVatCharged() {
        assertEquals("TAX INVOICE", AgencyDocumentModel.invoice(facts("375.00", "SENT", "0"), agency("4123456789"), GLOW).heading());
        assertEquals("INVOICE", AgencyDocumentModel.invoice(facts("375.00", "SENT", "0"), agency(null), GLOW).heading());
        assertEquals("INVOICE", AgencyDocumentModel.invoice(facts("0.00", "SENT", "0"), agency("4123456789"), GLOW).heading());
    }

    @Test void vatRateIsWorkedOutFromTheAmounts() {
        InvoiceDoc d = AgencyDocumentModel.invoice(facts("375.00", "SENT", "0"), agency("4123456789"), GLOW);
        assertEquals("15%", d.lines().get(0).vat());
        assertTrue(d.showVat());
        assertEquals("VAT 15%", d.totalRows().get(1).label());
    }

    @Test void amountDueIsTheBalanceAndPaymentsShowAsAnAdjustment() {
        InvoiceDoc d = AgencyDocumentModel.invoice(facts("375.00", "PARTIAL", "1000.00"), agency("4123456789"), GLOW);
        assertEquals(1, d.adjustmentRows().size());
        assertTrue(d.dueAmount().contains("1"));
        assertTrue(d.dueAmount().endsWith("875.00"));
    }

    @Test void aVoidInvoiceOwesNothingAndSaysSo() {
        InvoiceDoc d = AgencyDocumentModel.invoice(facts("375.00", "VOID", "0"), agency("4123456789"), GLOW);
        assertTrue(d.dueAmount().endsWith("0.00"));
        assertTrue(d.hasNotes());
        assertTrue(d.notes().contains("cancelled"));
    }

    @Test void bankDetailsAppearWithTheInvoiceNumberAsReferenceAndAreHiddenWhenBlank() {
        InvoiceDoc d = AgencyDocumentModel.invoice(facts("375.00", "SENT", "0"), agency("4123456789"), GLOW);
        assertTrue(d.hasBank());
        assertEquals("INV-7", d.bankRows().get(d.bankRows().size() - 1).value());
        Supplier none = new Supplier("A", null, null, null, null, null, null, null, null, null, null);
        assertFalse(AgencyDocumentModel.invoice(facts("0.00", "SENT", "0"), none, GLOW).hasBank());
    }

    @Test void addressBecomesOneLinePerRow() {
        InvoiceDoc d = AgencyDocumentModel.invoice(facts("375.00", "SENT", "0"), agency("4123456789"), GLOW);
        assertTrue(d.supplier().lines().contains("Sandton"));
        assertEquals("VAT No. 4123456789", d.supplier().taxLine());
    }

    @Test void statementListsBucketsOldestFirstAndFlagsLateOnes() {
        Map<String, BigDecimal> b = new java.util.LinkedHashMap<>();
        b.put("CURRENT", new BigDecimal("100")); b.put("D1_30", new BigDecimal("200"));
        StatementDoc s = AgencyDocumentModel.statement(LocalDate.of(2026, 12, 13), List.of(
                new OpenInvoice("INV-1", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 8), new BigDecimal("200"), BigDecimal.ZERO, new BigDecimal("200"), 35),
                new OpenInvoice("INV-2", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 20), new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("100"), 0)),
                b, new BigDecimal("300"), agency("4123456789"), GLOW);
        assertEquals(5, s.buckets().size());
        assertFalse(s.buckets().get(0).warn());
        assertTrue(s.buckets().get(1).warn());
        assertTrue(s.entries().get(0).warn());
        assertFalse(s.entries().get(1).warn());
        assertEquals("As at 13 December 2026", s.generatedText());
    }

    @Test void storedLinesAreShownInOrderWithThePeriodOnTheFirst() {
        var f = new InvoiceFacts("INV-8", "Booking management retainer, November 2026", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                new BigDecimal("2787.50"), new BigDecimal("0.00"), new BigDecimal("2787.50"), BigDecimal.ZERO, "SENT", null,
                java.util.List.of(new AgencyDocumentModel.LineFact("Retainer", "month", new BigDecimal("1.00"), new BigDecimal("2500.00"), new BigDecimal("2500.00")),
                        new AgencyDocumentModel.LineFact("Extra bookings", "booking", new BigDecimal("23.00"), new BigDecimal("12.50"), new BigDecimal("287.50"))));
        InvoiceDoc d = AgencyDocumentModel.invoice(f, agency(null), GLOW);
        assertEquals(2, d.lines().size());
        assertEquals("Retainer", d.lines().get(0).description());
        assertTrue(d.lines().get(0).hasSub());
        assertFalse(d.lines().get(1).hasSub());
        assertEquals("1", d.lines().get(0).qty());
        assertEquals("23", d.lines().get(1).qty());
        assertEquals("booking", d.lines().get(1).unit());
    }

    /** Made with the company's VAT setting: each line shows its own VAT, and only a registered company's document is a tax invoice. */
    @Test void linesWithTheirOwnVat() {
        java.util.function.BiFunction<String, String, InvoiceDoc> made = (type, vat) -> AgencyDocumentModel.invoice(new InvoiceFacts("INV-9", "x", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 8), null, null,
                new BigDecimal("200.00"), new BigDecimal(vat), new BigDecimal(vat).add(new BigDecimal("200.00")), BigDecimal.ZERO, "SENT", null,
                List.of(line("STANDARD".equals(type) ? "15.00" : "0.00", type), line("0.00", "STANDARD".equals(type) ? "EXEMPT" : type))), agency("4123456789"), GLOW);
        InvoiceDoc mixed = made.apply("STANDARD", "15.00");
        assertEquals("TAX INVOICE 15% exempt VAT 15%", mixed.heading() + " " + mixed.lines().get(0).vat() + " " + mixed.lines().get(1).vat() + " " + mixed.totalRows().get(1).label());
        InvoiceDoc zero = made.apply("ZERO_RATED", "0.00");
        assertEquals("TAX INVOICE VAT, zero-rated", zero.heading() + " " + zero.totalRows().get(1).label());
        assertEquals("INVOICE", made.apply("EXEMPT", "0.00").heading());
        InvoiceDoc none = made.apply("NOT_REGISTERED", "0.00");
        assertEquals("INVOICE false 1", none.heading() + " " + none.showVat() + " " + none.totalRows().size());
    }

    private static AgencyDocumentModel.LineFact line(String rate, String type) {
        return new AgencyDocumentModel.LineFact("Service", "month", BigDecimal.ONE, new BigDecimal("100.00"), new BigDecimal("100.00"), type, new BigDecimal(rate));
    }

    @Test void fractionalQuantitiesKeepTheirDecimals() {
        assertEquals("2.5", AgencyDocumentModel.quantityText(new BigDecimal("2.50")));
        assertEquals("100", AgencyDocumentModel.quantityText(new BigDecimal("100.00")));
        assertEquals("1", AgencyDocumentModel.quantityText(null));
    }

    @Test void anInvoiceWithoutStoredLinesStillShowsOneLine() {
        assertEquals(1, AgencyDocumentModel.invoice(facts("0.00", "SENT", "0"), agency(null), GLOW).lines().size());
    }

    @Test void creditsShowOnTheInvoiceAndReduceTheAmountDue() {
        var f = new InvoiceFacts("INV-9", "x", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 8), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                new BigDecimal("1000.00"), new BigDecimal("150.00"), new BigDecimal("1150.00"), new BigDecimal("500.00"), "PARTIAL", null, null, new BigDecimal("200.00"));
        InvoiceDoc d = AgencyDocumentModel.invoice(f, agency("4123456789"), GLOW);
        assertEquals(2, d.adjustmentRows().size());
        assertEquals("Credited", d.adjustmentRows().get(0).label());
        assertTrue(d.dueAmount().endsWith("450.00"));
    }

    @Test void aCreditNoteSaysWhatItCreditsAndWhy() {
        var f = new AgencyDocumentModel.CreditFacts("BAC00001", LocalDate.of(2026, 12, 14), "BAI00007", LocalDate.of(2026, 12, 1), "Service was down",
                new BigDecimal("500.00"), new BigDecimal("75.00"), new BigDecimal("575.00"));
        InvoiceDoc d = AgencyDocumentModel.creditNote(f, agency("4123456789"), GLOW);
        assertEquals("TAX CREDIT NOTE", d.heading());
        assertEquals("BAC00001", d.number());
        assertEquals("BAI00007", d.dueText());
        assertTrue(d.notes().contains("Service was down"));
        assertTrue(d.notes().contains("BAI00007"));
        assertEquals(1, d.lines().size());
        assertTrue(d.lines().get(0).description().contains("BAI00007"));
        assertEquals("Total credit", d.totalLabel());
        assertTrue(d.totalText().endsWith("575.00"));
        assertTrue(d.adjustmentRows().isEmpty());
        assertFalse(d.hasBank());
    }

    @Test void aCreditNoteWithoutVatIsNotATaxDocument() {
        var f = new AgencyDocumentModel.CreditFacts("BAC00002", LocalDate.of(2026, 12, 14), "BAI00008", LocalDate.of(2026, 12, 1), "Goodwill",
                new BigDecimal("100.00"), BigDecimal.ZERO, new BigDecimal("100.00"));
        assertEquals("CREDIT NOTE", AgencyDocumentModel.creditNote(f, agency("4123456789"), GLOW).heading());
        assertFalse(AgencyDocumentModel.creditNote(f, agency("4123456789"), GLOW).showVat());
    }
}
