package za.co.handyflow.platform.property.application.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.application.document.PropertyDocModels.*;

/**
 * Prints every Property template through the real engine (Thymeleaf + OpenHTMLtoPDF) with small but complete
 * models, and reads the text back. Catches: a template asking for an accessor the record doesn't have (Thymeleaf
 * fails), unescaped tenant text, glyphs the embedded font can't print, and missing key content.
 */
class PropertyDocumentTemplatesTest {

    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();
    private final DocumentBranding brand = DocumentBranding.of("Sunrise Property Holdings", "TEAL", null, null, true);
    private final Company co = new Company("Sunrise Property Holdings", "Sunrise Property Holdings (Pty) Ltd",
            List.of("14 Wessel Road, Rivonia, Sandton 2191", "011 807 2290 · Reg 2015/123456/07 · VAT 4123456789"));

    private Head head(String kind, String title, String number) {
        return new Head(kind, title, number, null, List.of(Fact.of("Date", "25 Dec 2026"), new Fact("Past due", "R2,150.00", "bad")),
                "Sunrise Property Holdings (Pty) Ltd · " + number, "Issued 25 Dec 2026 07:02 SAST",
                PropertyDocFormat.fingerprint("9c41e0b27a5d3f1864aa0c7e1b92d530aa"), null, true);
    }

    private final Party tenant = new Party("Statement for", "Thandi <b>Mokoena</b>", List.of("Unit 1A, Sunrise Apartments", "Rivonia 2128"));
    private final PayDetails pay = new PayDetails("First National Bank", "Sunrise Rentals", "6280 554 1932", "250655", "LS-2026-00042", "Use the reference.");
    private final List<Signature> sigs = List.of(new Signature("For the landlord", "Lerato Dube", "Signed electronically 28 Feb 2027 11:02"),
            new Signature("Tenant", "Thandi Mokoena", null));

    private String text(String template, Object doc) throws Exception {
        String html = renderer.html(template, Map.of("doc", doc, "co", co, "brand", brand));
        assertFalse(html.contains("<b>Mokoena</b>"), template + ": tenant text must be escaped");
        assertFalse(html.contains("${"), template + ": unresolved expression");
        byte[] pdf = renderer.pdf(template, Map.of("doc", doc, "co", co, "brand", brand));
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
        try (var d = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(d);
        }
    }

    @Test void statement() throws Exception {
        var doc = new StatementDoc(head("Statement", "Sunrise Apartments · Unit 1A", "ST-2026-00318"), tenant,
                "R2,150.00", "R9,336.40", "\u2212R8,950.00", "Amount due by 1 Jan 2027", "Includes R2,150.00 overdue", "R2,536.40",
                "Deposit held for you: R17,796.74", List.of(new Note("warn", "R2,150.00 was due on 1 December", "Please pay.")),
                List.of(new TxRow("1 Dec 2026", "", "Balance brought forward", null, "", "", "R2,150.00", "OPENING"),
                        new TxRow("1 Dec 2026", "CH-2026-11873", "Rent: December 2026", "Unit 1A", "R8,500.00", "", "R10,650.00", "CHARGE")),
                List.of(new AgeBucket("Not yet due", "R386.40", false), new AgeBucket("1–30 days late", "R2,150.00", true)),
                pay, "Questions? Lerato Dube.", new Slip("Thandi Mokoena", "Sunrise Apartments 1A", "LS-2026-00042", "1 Jan 2027", "R2,536.40"));
        String t = text("property-statement", doc);
        assertTrue(t.contains("R2,536.40"));
        assertTrue(t.contains("LS-2026-00042"));
        assertTrue(t.contains("\u2212R8,950.00"), "minus sign must print");
        assertTrue(t.contains("Remittance advice"));
    }

    @Test void receipt() throws Exception {
        var doc = new ReceiptDoc(head("Receipt", "Payment received", "RC-2026-03390"), tenant, "Received with thanks", "EFT · 3 Dec 2026",
                "R8,950.00", List.of(), List.of(new Line("Method", "EFT")), List.of(new Line("Unit", "1A")),
                List.of(new Allocation("CH-2026-11873", "Rent: December 2026", "1 Dec 2026", "R8,500.00", "R6,800.00", "R1,700.00")),
                List.of(new Tile("Balance now", "R2,150.00", "Rent and parking", "warn")), "Rental Housing Act section 5(3)(b).", sigs);
        String t = text("property-receipt", doc);
        assertTrue(t.contains("R8,950.00"));
        assertTrue(t.contains("How this payment was allocated".toUpperCase()) || t.contains("How this payment was allocated"));
    }

    @Test void taxInvoiceCarriesTheRequiredWords() throws Exception {
        var doc = new TaxInvoiceDoc(head("Tax invoice", "Rivonia Junction · Shop 3", "TI-2026-00412"),
                new Party("Supplier", "Sunrise Property Holdings (Pty) Ltd", List.of("VAT registration no. 4123456789")),
                new Party("To", "Bean There Coffee Roasters (Pty) Ltd", List.of("VAT registration no. 4870211345")),
                List.of(new InvoiceLine("1", "Rent: Shop 3", "86 m²", "Jan 2027", "R30,000.00", "R4,500.00", "R34,500.00")),
                List.of(new Line("Standard rate (15%) supplies", "R30,000.00")), "R30,000.00", "VAT at 15%", "R4,500.00",
                "Total due by 1 Jan 2027", "R34,500.00", List.of(), pay, "Section 20 of the VAT Act.");
        String t = text("property-tax-invoice", doc);
        assertTrue(t.toUpperCase().contains("TAX INVOICE"));
        assertTrue(t.contains("4123456789") && t.contains("4870211345"));
        assertTrue(t.contains("R34,500.00"));
    }

    @Test void inspectionWithAndWithoutComparison() throws Exception {
        var finding = new Finding("Lounge", "Walls", "Good", "ok", "Damaged", "bad", "Crack", "P1", "R850.00");
        var room = new Room("Lounge", List.of(new RoomItem("Walls", "Good", "ok", "Damaged", "bad", "See findings", "P1")));
        for (boolean compare : new boolean[]{true, false}) {
            var doc = new InspectionDoc(head(compare ? "Move-out inspection" : "Routine inspection", "Unit 1A", "IN-2027-00031"),
                    List.of(new Tile("Items checked", "22", "5 rooms", "")), List.of(new Line("Tenant", "Present")),
                    List.of(new Line("Water", "1,236.2 kl")), compare, "What changed", List.of(finding), "R850.00", List.of(room),
                    "Condition key", "Photos", List.of(), "We inspected together.", sigs, "RHA s5(3)(e).");
            String t = text("property-inspection-report", doc);
            assertTrue(t.contains("R850.00"));
            // The "Good" chip only appears in the move-in column, which a report without comparison leaves out.
            assertEquals(compare, t.toUpperCase().contains("GOOD"), "comparison column shown only when comparing");
        }
    }

    @Test void depositRefund() throws Exception {
        var doc = new DepositDoc(head("Deposit refund statement", "Unit 1A", "DR-2027-00009"), tenant,
                List.of(new Step("Deposit received", "R17,000.00", null, true), new Step("Deductions", "\u2212R4,262.10", "bad", false)),
                "Refunded to you", "EFT on 9 Mar 2027", "R13,794.81", List.of(), true,
                List.of(new Deduction("1", "Lounge wall", "Damage", "IN-2027-00031 P1", "R850.00")), "R850.00",
                List.of(KeyFact.of("Refund deadline", "18 Mar 2027", "14 days after repairs")), "Interest",
                List.of(new InterestRow("Mar 2026", "6.15%", "R88.80", "R17,088.80")), "RHA s5(3).", sigs);
        String t = text("property-deposit-statement", doc);
        assertTrue(t.contains("R13,794.81") && t.contains("R88.80"));
    }

    @Test void notice() throws Exception {
        var doc = new NoticeDoc(head("Notice", "Lease expiry and offer to renew", "NT-2026-00077"), tenant,
                List.of(new Line("Your contact", "Lerato Dube")), "Your lease ends on 28 February 2027", "Dear Ms Mokoena",
                List.of("Your fixed-term lease ends."), List.of(new KeyFact("Please reply by", "29 Jan 2027", null, "warn")),
                List.of(new Option("1", "Renew", "At R9,180.00.")), List.of("Questions? Call us."), "Yours sincerely",
                List.of(new Signature("For the landlord", "Lerato Dube", null)), null, "CPA s14(2)(c).");
        String t = text("property-notice", doc);
        assertTrue(t.contains("29 Jan 2027") && t.contains("Renew"));
    }

    @Test void leaseSchedule() throws Exception {
        var doc = new LeaseScheduleDoc(head("Residential lease", "Schedule of particulars", "LS-2026-00042"),
                List.of(new Party("Landlord", "Sunrise", List.of()), new Party("gap", "", List.of()), new Party("Tenant", "Thandi Mokoena", List.of("ID " + PropertyDocFormat.mask("9001015026083")))),
                List.of(new ScheduleGroup("1. The premises", List.of(new ScheduleRow("1.1", "Unit", "Unit 1A", null)))),
                List.of(), "The parties agree.", sigs, true, "RHA; CPA.");
        String t = text("property-lease-schedule", doc);
        assertTrue(t.contains("6083") && !t.contains("9001015026083"), "ID must be masked");
        assertTrue(t.contains("Initials"));
    }

    @Test void ownerStatement() throws Exception {
        var doc = new OwnerStatementDoc(head("Owner statement", "Oak Mews", "OS-2026-00045"), tenant,
                List.of(new Step("Collected", "R40,300.00", null, true)), "Paid to you", "EFT", "R31,405.40",
                List.of(new OwnerUnit("Unit 1", "J. Botha", "R12,400.00", "R12,400.00", "R0.00", "Paid", "ok")),
                "R12,400.00", "R12,400.00", "R0.00",
                List.of(new OwnerDeduction("31 Dec 2026", "Commission", "Sunrise", "R3,224.00", "R483.60", "R3,707.60")), "R3,707.60",
                List.of(KeyFact.of("Collected", "R381,240.00", null)), "Trust account.");
        assertTrue(text("property-owner-statement", doc).contains("R31,405.40"));
    }

    @Test void landscapeReport() throws Exception {
        var doc = new ReportDoc(head("Rent roll", "All properties", "RPT-2026-0122"), List.of(new Tile("Rent roll", "R108,450.00", "Let units", "")),
                List.of(new Column("Unit", "", "width:10%"), new Column("Rent", "num", "width:10%")),
                List.of(new ReportGroup("Sunrise Apartments", List.of(List.of(new Cell("1A", "b"), Cell.num("R8,500.00"))),
                        List.of(new Cell("Subtotal", "b"), Cell.num("R8,500.00")))),
                List.of(new Cell("Total", "b"), Cell.num("R8,500.00")), "Notes.");
        assertTrue(text("property-report", doc).contains("R108,450.00"));
    }

    @Test void formats() {
        assertEquals("R12,345.67", PropertyDocFormat.money(new BigDecimal("12345.665")));
        assertEquals("\u2212R8,950.00", PropertyDocFormat.money(new BigDecimal("-8950")));
        assertEquals("\u2212R8,950.00", PropertyDocFormat.credit(new BigDecimal("8950")));
        assertEquals("", PropertyDocFormat.credit(BigDecimal.ZERO));
        assertEquals("—", PropertyDocFormat.money(null));
        assertEquals("1 Dec 2026", PropertyDocFormat.date(LocalDate.of(2026, 12, 1)));
        assertEquals("1 December 2026", PropertyDocFormat.longDate(LocalDate.of(2026, 12, 1)));
        assertEquals("6.15%", PropertyDocFormat.percent(new BigDecimal("0.0615")));
        assertEquals("8%", PropertyDocFormat.percent(new BigDecimal("8.00")));
        assertEquals("·········6083", PropertyDocFormat.mask("9001015026083"));
        assertEquals("9c41e0b27a5d3f18 64aa0c7e1b92d530", PropertyDocFormat.fingerprint("9c41e0b27a5d3f1864aa0c7e1b92d530ffff"));
    }
}
