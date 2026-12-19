package za.co.handyflow.platform.supplychain.application.internal.documents;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.supplychain.application.internal.documents.ScmDocModels.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Layout rules of the Supply Chain PDFs, checked on the HTML the builders hand to the renderer. */
class ScmDocumentsTest {

    private static final Company CO = ScmLetterhead.company("Mokoena Civils (Pty) Ltd",
            Map.of("street", "14 Industria Road", "suburb", "Wadeville", "city", "Germiston", "postalCode", "1422"),
            "011 824 5500", "procurement@mokoenacivils.co.za", "4120287765");
    private static final DocumentBranding BRAND = DocumentBranding.of(CO.name(), "TEAL", null, null, true);
    private static final Party SUPPLIER = new Party("Supplier", "Highveld Steel <CC>", List.of("88 Main Reef Road"));
    private static final Party DELIVER = new Party("Deliver to", "Main warehouse", List.of("14 Industria Road"));

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static PurchaseOrder po(String status, int revision, String currency, List<PoLine> lines) {
        return new PurchaseOrder("PO-00042", revision, status, LocalDate.of(2026, 12, 3), LocalDate.of(2027, 1, 11),
                currency, 30, "KLR-07", "Q-1", SUPPLIER, DELIVER, lines, d("1000.00"), d("150.00"), d("1150.00"),
                "Call before arrival", null, "Naledi Khumalo", Instant.parse("2026-12-03T12:05:00Z"), "Sipho", null);
    }

    private static final List<PoLine> LINES = List.of(
            new PoLine("Rebar Y12", "HS-Y12", d("10"), d("100.00"), d("15"), d("150.00"), d("1000.00"), null, null));

    @Test
    void purchaseOrderCarriesTenantLetterheadNotHandyFlow() {
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "19 Dec 2026 10:42");
        assertTrue(html.contains("Mokoena Civils (Pty) Ltd"));
        assertTrue(html.contains("14 Industria Road"));
        assertTrue(html.contains("VAT 4120287765"));
        assertFalse(html.contains("HandyFlow"), "the platform name must not appear on a tenant's purchase order");
        assertTrue(html.contains("#0D9488"), "tenant accent colour");
    }

    @Test
    void escapesSupplierText() {
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "x");
        assertTrue(html.contains("Highveld Steel &lt;CC&gt;"));
        assertFalse(html.contains("Steel <CC>"));
    }

    @Test
    void liveOrderHasNoWatermarkAndShowsApprovalStamp() {
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "x");
        assertFalse(html.contains("class=\"watermark"));
        assertTrue(html.contains("Approved electronically 3 Dec 2026 14:05"), "SAST time");
    }

    @Test
    void draftPendingAndCancelledOrdersAreWatermarked() {
        assertEquals("DRAFT", ScmDocuments.poWatermark("DRAFT"));
        assertEquals("NOT APPROVED", ScmDocuments.poWatermark("PENDING_APPROVAL"));
        assertEquals("CANCELLED", ScmDocuments.poWatermark("CANCELLED"));
        assertNull(ScmDocuments.poWatermark("SENT"));
        String pending = ScmDocuments.purchaseOrder(BRAND, CO, po("PENDING_APPROVAL", 1, "ZAR", LINES), "x");
        assertTrue(pending.contains(">NOT APPROVED</div>"));
        assertFalse(pending.contains("Approved electronically"), "no approval stamp before approval");
        assertTrue(ScmDocuments.purchaseOrder(BRAND, CO, po("CANCELLED", 1, "ZAR", LINES), "x")
                .contains("This order has been cancelled"));
    }

    @Test
    void neverPrintsRawStatusWords() {
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("PARTIALLY_RECEIVED", 1, "ZAR", LINES), "x");
        assertFalse(html.contains("PARTIALLY_RECEIVED"));
    }

    @Test
    void revisionShowsInReferenceAndNotice() {
        assertEquals("PO-00042", ScmDocuments.poReference("PO-00042", 1));
        assertEquals("PO-00042 rev 3", ScmDocuments.poReference("PO-00042", 3));
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 3, "ZAR", LINES), "x");
        assertTrue(html.contains("This revision replaces all earlier versions of PO-00042"));
    }

    @Test
    void foreignCurrencyIsWrittenWithItsCode() {
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "USD", LINES), "x");
        assertTrue(html.contains("USD\u00A01\u00A0150.00"), "total in USD");
        assertFalse(html.contains("R\u00A01\u00A0150.00"));
        assertTrue(html.contains("Order total (USD)"));
        // and the thread is back to rand afterwards
        assertTrue(ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "x").contains("R\u00A01\u00A0150.00"));
    }

    @Test
    void vatIsSplitPerRateWhenRatesDiffer() {
        List<PoLine> mixed = List.of(
                new PoLine("A", null, d("1"), d("100"), d("15"), d("15.00"), d("100"), null, null),
                new PoLine("B", null, d("1"), d("50"), d("0"), d("0"), d("50"), null, null),
                new PoLine("C", null, d("2"), d("10"), d("15.00"), d("3.00"), d("20"), null, null));
        Map<BigDecimal, BigDecimal> byRate = ScmDocuments.vatByRate(mixed);
        assertEquals(2, byRate.size());
        assertEquals(0, byRate.get(d("15")).compareTo(d("18.00")));
        String html = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", mixed), "x");
        assertTrue(html.contains(">VAT 0%<") && html.contains(">VAT 15%<"));
    }

    @Test
    void paymentTermsComeFromSupplierDays() {
        assertEquals("30 days", ScmDocuments.paymentTerms(30));
        assertEquals("Cash on delivery", ScmDocuments.paymentTerms(0));
        assertEquals("As agreed", ScmDocuments.paymentTerms(null));
    }

    @Test
    void fingerprintChangesWhenTheOrderChanges() {
        String a = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "x");
        String b = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 2, "ZAR", LINES), "x");
        String fa = a.substring(a.indexOf("Fingerprint ") + 12, a.indexOf("Fingerprint ") + 21);
        String fb = b.substring(b.indexOf("Fingerprint ") + 12, b.indexOf("Fingerprint ") + 21);
        assertNotEquals(fa, fb);
        String again = ScmDocuments.purchaseOrder(BRAND, CO, po("SENT", 1, "ZAR", LINES), "later");
        assertEquals(fa, again.substring(again.indexOf("Fingerprint ") + 12, again.indexOf("Fingerprint ") + 21));
    }

    private static GoodsReceipt grn(String status, List<GrnLine> lines) {
        return new GoodsReceipt("GRN-00018", status, LocalDate.of(2027, 1, 8), "PO-00042", "DN 1", "Lerato Dube", "ZAR",
                SUPPLIER, new Party("Received at", "Site 7", List.of()), lines, null,
                Instant.parse("2027-01-08T09:20:00Z"), "REVERSED".equals(status) ? Instant.parse("2027-01-09T09:20:00Z") : null,
                "REVERSED".equals(status) ? "Wrong order" : null);
    }

    @Test
    void goodsReceiptCountsRejectionsAndAcceptedValue() {
        List<GrnLine> lines = List.of(
                new GrnLine("Mesh", d("60"), d("60"), d("4"), "Bent", "DAMAGED", d("10.00"), null, null, null, d("4")),
                new GrnLine("Wire", d("12"), d("12"), d("0"), null, "GOOD", d("5.00"), "LOT-1", LocalDate.of(2028, 6, 30), null, d("0")));
        String html = ScmDocuments.goodsReceipt(BRAND, CO, grn("POSTED", lines), "x");
        assertTrue(html.contains("1 line with rejections"));
        assertTrue(html.contains("R\u00A0620.00"), "accepted value 56 x 10 + 12 x 5");
        assertTrue(html.contains("Rejected goods"));
        assertTrue(html.contains("Lot LOT-1 · Expires 30 Jun 2028"));
        assertTrue(html.contains("Posted to stock 8 Jan 2027 11:20"));
        assertFalse(html.contains("class=\"watermark"));
    }

    @Test
    void reversedReceiptIsWatermarkedAndExplained() {
        List<GrnLine> lines = List.of(new GrnLine("Wire", d("1"), d("1"), d("0"), null, "GOOD", d("5"), null, null, null, null));
        String html = ScmDocuments.goodsReceipt(BRAND, CO, grn("REVERSED", lines), "x");
        assertTrue(html.contains(">REVERSED</div>"));
        assertTrue(html.contains("Reason: Wrong order."));
        assertFalse(html.contains("Rejected goods"));
    }

    @Test
    void remittanceShowsMaskedAccountAndTotal() {
        Remittance r = new Remittance("EFT-77", LocalDate.of(2027, 2, 6), "ZAR", new Party("Paid to", "Highveld", List.of()),
                "FNB ****4821", List.of(new RemittanceLine("INV-1", "SINV-1", LocalDate.of(2027, 1, 9), "PO-00042",
                LocalDate.of(2027, 2, 8), d("1150.00"), d("1150.00"))));
        String html = ScmDocuments.remittance(BRAND, CO, r, "x");
        assertTrue(html.contains("FNB ****4821"));
        assertTrue(html.contains("R\u00A01\u00A0150.00"));
        assertTrue(html.contains("Payment EFT-77"));
        assertTrue(html.contains("procurement@mokoenacivils.co.za quoting the payment reference"));
    }

    @Test
    void letterheadLeavesOutMissingParts() {
        Company bare = ScmLetterhead.company("Acme", null, null, null, null);
        assertTrue(bare.lines().isEmpty());
        assertNull(bare.taxLine());
        assertEquals("Acme", bare.footerLine());
    }
}
