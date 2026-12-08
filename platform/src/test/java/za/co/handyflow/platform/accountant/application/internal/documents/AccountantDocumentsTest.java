package za.co.handyflow.platform.accountant.application.internal.documents;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.documents.AccDocModels.*;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accountant.application.internal.documents.AccDocFixtures.*;

/**
 * The Accountant documents: what each one must say (VAT Act s20(4) and s21(3) particulars, balances, ageing, review
 * state), the rules behind the titles, escaping, file names, and a real print of every document through the shared
 * OpenHTMLtoPDF renderer with the text read back by PDFBox.
 */
class AccountantDocumentsTest {

    /** Non-breaking spaces from DocumentFormat.money become plain spaces so assertions read naturally. */
    private static String n(String html) { return html.replace(' ', ' '); }

    // ── invoice / tax invoice / fee note ──────────────────────────────────────

    @Test
    void registeredPracticeChargingVatPrintsAFullTaxInvoice() {
        String h = n(AccountantDocuments.invoice(taxInvoice(), FIRM, brand()));
        assertTrue(h.contains(">Tax invoice<"), "the words 'tax invoice' (s20(4)(a))");
        assertTrue(h.contains("Mokoena & Partners Inc.") || h.contains("Mokoena &amp; Partners Inc."), "supplier name");
        assertTrue(h.contains("1115 Burnett Street, Hatfield"), "supplier address");
        assertTrue(h.contains("4710263548"), "supplier VAT number");
        assertTrue(h.contains("Lethabo Civil Works (Pty) Ltd") && h.contains("22 Watermeyer Street, Silverton") && h.contains("4920187364"),
                "recipient name, address and VAT number");
        assertTrue(h.contains("FN-2026-0142") && h.contains("3 November 2026"), "serial number and date of issue");
        assertTrue(h.contains("R 8 280.00") && h.contains("VAT at 15%") && h.contains("R 1 242.00") && h.contains("R 9 522.00"),
                "value, VAT and total");
        assertTrue(h.contains("R 4 522.00") && h.contains("OVERDUE"), "balance after a part payment, overdue");
        assertTrue(h.contains("62874519302") && h.contains("250655"), "bank details");
    }

    @Test
    void unregisteredPracticeNeverClaimsATaxInvoice() {
        String h = n(AccountantDocuments.invoice(draftInvoice(), NO_BANK, plain()));
        assertTrue(h.contains(">Invoice<"));
        assertFalse(h.contains("Tax invoice"));
        assertFalse(h.contains("VAT at"), "no VAT column or line when none is charged");
        assertTrue(h.contains("class=\"watermark\">DRAFT<"));
        assertTrue(h.contains("contact us for our banking details"));
    }

    @Test
    void fixedFeeIsOneChargeWithTheWorkListedWithoutAmounts() {
        String h = n(AccountantDocuments.invoice(draftInvoice(), NO_BANK, plain()));
        assertTrue(h.contains("Professional fees as agreed") && h.contains("Work covered by this fee"));
        assertFalse(h.contains("R 3 150.00"), "time values that are not charged are not printed");
        assertTrue(h.contains("R 3 500.00"));
    }

    @Test
    void feeNoteWithItsOwnTaxInvoiceIsNotASecondTaxInvoice() {
        String h = n(AccountantDocuments.invoice(feeNoteWithTaxInvoice(), FIRM, brand()));
        assertTrue(h.contains(">Fee note<"));
        assertTrue(h.contains("TI-000027"));
        assertFalse(h.contains(">Tax invoice<"));
        assertTrue(h.contains(">PAID<"));
    }

    @Test
    void headingRules() {
        assertEquals("Invoice", AccDocRules.invoiceHeading(false, new BigDecimal("15"), false, null, null).title());
        assertEquals("Invoice", AccDocRules.invoiceHeading(false, BigDecimal.ZERO, true, null, null).title());
        assertEquals("Tax invoice", AccDocRules.invoiceHeading(false, new BigDecimal("15"), true, null, null).title());
        assertEquals("Tax invoice", AccDocRules.invoiceHeading(true, BigDecimal.ZERO, false, null, null).title());
        assertEquals("Fee note", AccDocRules.invoiceHeading(false, new BigDecimal("15"), true, "TI-1", "1 May 2026").title());
    }

    @Test
    void statusRules() {
        assertEquals("OVERDUE", AccDocRules.invoiceStatus("SENT", d("2026-12-01"), new BigDecimal("1"), TODAY).pill());
        assertEquals("AWAITING PAYMENT", AccDocRules.invoiceStatus("SENT", d("2026-12-31"), new BigDecimal("1"), TODAY).pill());
        assertEquals("PART PAID", AccDocRules.invoiceStatus("PARTIAL", d("2026-12-31"), new BigDecimal("1"), TODAY).pill());
        assertEquals("VOID", AccDocRules.invoiceStatus("WRITTEN_OFF", null, BigDecimal.ZERO, TODAY).watermark());
        assertEquals("DRAFT", AccDocRules.invoiceStatus("DRAFT", null, BigDecimal.ONE, TODAY).watermark());
    }

    // ── credit note ───────────────────────────────────────────────────────────

    @Test
    void creditNoteCarriesTheSection21Particulars() {
        String h = n(AccountantDocuments.creditNote(creditNote(), FIRM, brand()));
        assertTrue(h.contains(">Credit note<") && h.contains("CN-000004") && h.contains("5 December 2026"));
        assertTrue(h.contains("TI-000027") && h.contains("1 November 2026"), "the tax invoice it reduces, and its date");
        assertTrue(h.contains("prepared twice in error"), "the reason");
        assertTrue(h.contains("R 1 300.00") && h.contains("R 195.00") && h.contains("R 1 495.00"), "value, VAT and total");
        assertTrue(h.contains("4710263548") && h.contains("4920187364"), "both VAT numbers");
    }

    // ── statements ────────────────────────────────────────────────────────────

    @Test
    void statementRunsTheBalanceAndAgesTheOpenItems() {
        String h = n(AccountantDocuments.statement(statement(), FIRM, brand()));
        assertTrue(h.contains("Opening balance") && h.contains("R 2 415.00"));
        assertTrue(h.contains("R 13 607.00"), "closing balance = opening + fees − payments");
        assertTrue(h.contains("OVERDUE R 6 937.00"), "overdue = 61–90 (R 2 415) + 1–30 (R 4 522)");
        assertTrue(h.contains("Remittance advice") && h.contains("LETH-0007"));
    }

    @Test
    void ageingBuckets() {
        assertEquals(0, AccDocRules.bucket(d("2026-12-07"), TODAY));
        assertEquals(1, AccDocRules.bucket(d("2026-12-06"), TODAY));
        assertEquals(2, AccDocRules.bucket(d("2026-11-06"), TODAY));
        assertEquals(3, AccDocRules.bucket(d("2026-10-07"), TODAY));
        assertEquals(4, AccDocRules.bucket(d("2026-09-07"), TODAY));
    }

    @Test
    void groupStatementSaysEachFeeNoteStaysWithItsClient() {
        String h = n(AccountantDocuments.groupStatement(groupStatement(), FIRM, brand()));
        assertTrue(h.contains("Lethabo Plant Hire (Pty) Ltd") && h.contains("Lethabo Family Trust"));
        assertTrue(h.contains("remains payable by the client named on it"));
        assertTrue(h.contains("do not have access"), "hidden clients are mentioned, not silently dropped");
        assertTrue(h.contains("R 19 622.00"));
    }

    // ── receipt ───────────────────────────────────────────────────────────────

    @Test
    void receiptShowsWhatIsLeft() {
        String h = n(AccountantDocuments.receipt(receipt(), FIRM, brand()));
        assertTrue(h.contains("FN-2026-0142-R1") && h.contains("R 5 000.00") && h.contains("R 4 522.00") && h.contains("PART PAYMENT"));
        assertTrue(h.contains("not a tax invoice"));
        assertEquals("FN-1-R3", AccDocRules.receiptNumber("FN-1", 3));
    }

    // ── engagement letter ─────────────────────────────────────────────────────

    @Test
    void letterPrintsItsFrozenWordingAsSectionsWithSignatureBlocks() {
        String h = n(AccountantDocuments.engagementLetter(letter(), FIRM, brand()));
        assertTrue(h.contains("<h3>1. Services covered</h3>") && h.contains("<h3>7. Ending this letter</h3>"));
        assertTrue(h.contains("Protection of Personal Information Act"));
        assertTrue(h.contains("Please confirm your acceptance"));
        assertFalse(h.contains("ENGAGEMENT LETTER:"), "the text's own header is laid out, not repeated");
        assertTrue(h.contains("Accepted for Lethabo Civil Works (Pty) Ltd") && h.contains("Name and capacity"));
        assertTrue(h.contains("AWAITING ACCEPTANCE"));
    }

    @Test
    void letterWithoutNumberedSectionsLosesNoWords() {
        List<AccDocRules.LetterSection> s = AccDocRules.letterSections("Dear client\n\nWe will do the work.\n\nRegards");
        assertEquals(3, s.size());
        assertTrue(s.stream().allMatch(x -> x.heading() == null));
    }

    // ── trial balance ─────────────────────────────────────────────────────────

    @Test
    void trialBalanceGroupsBalancesAndShowsTheReviewState() {
        String h = n(AccountantDocuments.trialBalance(trialBalance(), FIRM, brand()));
        assertTrue(h.contains("Total assets") && h.contains("Total liabilities") && h.contains("Total expenses"));
        assertTrue(h.contains(">Balanced<"));
        assertTrue(h.contains("R 3 663 583.23"));
        assertTrue(h.contains("REVIEWED · NOT SIGNED OFF") && h.contains("class=\"watermark\">DRAFT<"));
        assertTrue(h.contains("Lerato Mokoena") && h.contains("Thandi Nkosi"));
        assertTrue(h.contains("1 account with no balance"), "a zero account is hidden and counted");
    }

    @Test
    void outOfBalanceTrialBalanceSaysSo() {
        TrialBalance tb = trialBalance();
        List<TbLine> lines = new java.util.ArrayList<>(tb.lines());
        lines.add(new TbLine("9999", "Suspense", "ASSET", BigDecimal.ZERO, new BigDecimal("10.00"), BigDecimal.ZERO, new BigDecimal("10.00")));
        String h = n(AccountantDocuments.trialBalance(new TrialBalance(tb.client(), tb.year(), tb.month(), tb.yearState(), lines, true, TODAY), FIRM, brand()));
        assertTrue(h.contains("Out of balance") && h.contains("does not balance"));
    }

    // ── safety ────────────────────────────────────────────────────────────────

    @Test
    void everythingTypedByUsersIsEscaped() {
        Client evil = new Client("<script>alert(1)</script> & Co", null, null, null, null, List.of("\"><img src=x>"), null);
        String h = AccountantDocuments.receipt(new Receipt("X-R1", evil, TODAY, "EFT", "</td>", BigDecimal.ONE, "X", TODAY,
                BigDecimal.ONE, BigDecimal.ZERO, null), NO_BANK, plain());
        assertFalse(h.contains("<script>"));
        assertFalse(h.contains("<img src=x>"));
        assertTrue(h.contains("&lt;script&gt;"));
    }

    @Test
    void fileNamesAreSafe() {
        assertEquals("FN-2026-0142 Lethabo Civil Works (Pty) Ltd.pdf", AccDocRules.fileName("FN-2026-0142", "Lethabo Civil Works (Pty) Ltd"));
        assertEquals("A B x y z.pdf", AccDocRules.fileName("A/B", "x\"y\r\nz"));
        String cd = AccDocRules.contentDisposition("FN-1 Sōn.pdf");
        assertTrue(cd.startsWith("attachment; filename=\"FN-1 S_n.pdf\""));
        assertTrue(cd.contains("filename*=UTF-8''FN-1%20S%C5%8Dn.pdf"));
    }

    @Test
    void addressesPrintOverSeveralLines() {
        assertEquals(List.of("12 Long Street", "Gardens", "Cape Town, 8001"),
                AccountantDocumentService.address("12 Long Street", "Gardens", "Cape Town", "8001"));
        assertEquals(List.of("2nd Floor, Block C", "Hatfield", "Pretoria, 0083"),
                AccountantDocumentService.address("2nd Floor, Block C", "Hatfield", "Pretoria", "0083"));
        assertEquals(List.of("1 Main Road", "Rosebank", "Johannesburg, 2196"),
                AccountantDocumentService.splitAddress("1 Main Road, Rosebank, Johannesburg, 2196"));
        assertEquals(List.of(), AccountantDocumentService.splitAddress(" "));
    }

    // ── a real print of every document ────────────────────────────────────────

    @Test
    void everyDocumentPrintsThroughTheSharedRenderer() throws Exception {
        HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();
        Map<String, Supplier<String>> docs = new java.util.LinkedHashMap<>();
        docs.put("Tax invoice", () -> AccountantDocuments.invoice(taxInvoice(), FIRM, brand()));
        docs.put("Invoice", () -> AccountantDocuments.invoice(draftInvoice(), NO_BANK, plain()));
        docs.put("Credit note", () -> AccountantDocuments.creditNote(creditNote(), FIRM, brand()));
        docs.put("Statement", () -> AccountantDocuments.statement(statement(), FIRM, brand()));
        docs.put("Group statement", () -> AccountantDocuments.groupStatement(groupStatement(), FIRM, brand()));
        docs.put("Receipt", () -> AccountantDocuments.receipt(receipt(), FIRM, brand()));
        docs.put("Engagement letter", () -> AccountantDocuments.engagementLetter(letter(), FIRM, brand()));
        docs.put("Trial balance", () -> AccountantDocuments.trialBalance(trialBalance(), FIRM, brand()));
        for (var e : docs.entrySet()) {
            byte[] pdf = renderer.pdf(AccountantDocuments.TEMPLATE, Map.of("html", e.getValue().get()));
            assertTrue(pdf.length > 1000 && new String(pdf, 0, 5).equals("%PDF-"), e.getKey());
            try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
                String text = new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replace(' ', ' ');
                assertTrue(text.contains(e.getKey()), e.getKey() + " title is printed");
                assertTrue(text.contains("Page 1 of"), e.getKey() + " has page numbers");
                assertTrue(doc.getNumberOfPages() <= 2, e.getKey() + " fits on at most two pages");
            }
        }
    }
}
