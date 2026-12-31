package za.co.handyflow.platform.warehousing.application.internal.documents;

import java.math.BigDecimal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.*;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.warehousing.application.internal.documents.WhseSamples.*;

/** What the Warehousing PDFs say, checked on the HTML the builders hand to the renderer. */
class WhseDocumentsTest {

    private static final char NBSP = '\u00A0';

    private static String invoiceHtml(Company co, Invoice inv) { return WhseDocuments.invoice(BRAND, co, inv, TODAY, "26 Dec 2026 09:00").replace(NBSP, ' '); }

    @Test
    @DisplayName("it is a tax invoice only when VAT is charged by an operator with a VAT number")
    void taxInvoiceWording() {
        assertTrue(invoiceHtml(VAT_CO, invoice("APPROVED", "150.00", "0", "810.00")).contains("<div class=\"doc-title\">Tax invoice</div>"));
        String noVat = invoiceHtml(VAT_CO, invoice("APPROVED", "0", "0", "810.00"));
        assertTrue(noVat.contains("<div class=\"doc-title\">Invoice</div>"));
        assertTrue(noVat.contains("No VAT has been charged on this invoice."));
        assertTrue(invoiceHtml(CO, invoice("APPROVED", "150.00", "0", "810.00")).contains("<div class=\"doc-title\">Invoice</div>"));
    }

    @Test
    @DisplayName("made with the company's VAT setting: zero-rated is still a tax invoice that shows its VAT, not registered is an invoice without a VAT line")
    void vatFromTheCompanySetting() {
        java.util.function.Function<String, String> html = type -> { var i = invoice("SENT", "0", "0", "810.00"); return invoiceHtml(VAT_CO, new WhseDocModels.Invoice(i.number(), i.status(), i.invoiceDate(), i.dueDate(),
                i.firstDay(), i.lastDay(), i.site(), i.billedTo(), null, i.charges(), i.subtotal(), i.vat(), i.total(), i.paid(), i.goodsStorage(), i.positionFees(), i.storage(), i.positions(), i.handling(),
                i.handlingNote(), i.minimumApplied(), type, BigDecimal.ZERO)); };
        assertTrue(html.apply("ZERO_RATED").contains("<div class=\"doc-title\">Tax invoice</div>"));
        assertTrue(html.apply("ZERO_RATED").contains("VAT, zero-rated"));
        assertTrue(html.apply("NOT_REGISTERED").contains("<div class=\"doc-title\">Invoice</div>"));
        assertFalse(html.apply("NOT_REGISTERED").contains("Subtotal excl. VAT"));
    }

    @Test
    @DisplayName("a draft carries a watermark, says it is not a tax invoice and does not ask for payment")
    void draft() {
        String html = invoiceHtml(CO, invoice("DRAFT", "0", "0", "810.00"));
        assertTrue(html.contains("This is not a tax invoice and must not be paid"));
        assertTrue(html.contains("class=\"watermark"));
        assertFalse(html.contains("How to pay"));
        assertFalse(html.contains("Amount due"));
    }

    @Test
    @DisplayName("an approved invoice shows bank details, the reference to use and what is still owed")
    void payment() {
        String html = invoiceHtml(CO, invoice("PARTIALLY_PAID", "0", "400.00", "810.00"));
        assertTrue(html.contains("0001234567") && html.contains("How to pay"));
        assertTrue(html.contains("R 600.00"));
        assertFalse(html.contains("class=\"watermark"));
        String noBank = invoiceHtml(company(null, new Bank(null, null, null)), invoice("APPROVED", "0", "0", "810.00"));
        assertTrue(noBank.contains("Please ask us for our banking details: accounts@example.co.za."));
        assertFalse(invoiceHtml(CO, invoice("PAID", "0", "1000.00", "810.00")).contains("How to pay"));
    }

    @Test
    @DisplayName("the storage working is listed, and any difference from the charge is said out loud")
    void storageWorking() {
        String same = invoiceHtml(CO, invoice("APPROVED", "0", "0", "810.00"));
        assertTrue(same.contains("5 400") && same.contains("R 4.50") && same.contains("600 unit-days free"));
        assertFalse(same.contains("The storage listed adds up to"));
        assertTrue(invoiceHtml(CO, invoice("APPROVED", "0", "0", "800.00")).contains("The storage listed adds up to R 810.00; this invoice charges R 800.00."));
    }

    @Test
    void vatRateIsShownOnlyWhenItIsCertain() {
        assertEquals("", WhseDocuments.vatRate(d("1000.00"), d("123.45")));
        assertTrue(WhseDocuments.vatRate(d("15535.93"), d("2330.39")).contains("15"));
    }

    @Test
    @DisplayName("names are escaped and HandyFlow never appears as the sender")
    void escapedAndOwnBrand() {
        for (String html : List.of(invoiceHtml(CO, invoice("APPROVED", "0", "0", "810.00")),
                WhseDocuments.packingSlip(BRAND, CO, slip("SHIPPED", false), ZONE, "x"), WhseDocuments.manifest(BRAND, CO, manifest("OPEN"), ZONE, "x"),
                WhseDocuments.stockStatement(BRAND, CO, stock(), "x"), WhseDocuments.packageLabel(label("PO-1", "1 Road", PLAIN)))) {
            assertTrue(html.contains("Foods &lt;CC&gt;"));
            assertFalse(html.contains("Foods <CC>"));
            assertFalse(html.contains("HandyFlow"));
        }
    }

    @Test
    void packingSlip() {
        String html = WhseDocuments.packingSlip(BRAND, CO, slip("SHIPPED", true), ZONE, "x");
        assertTrue(html.contains("LOT1") && html.contains("exp 1 Mar 2027") && html.contains("SER-1"));
        assertTrue(html.contains("To follow") && html.contains("Part delivery"));
        assertTrue(html.contains("Handle with care: Chilled, Fragile"));
        assertTrue(html.contains("Received by"));
        assertFalse(html.contains("SHIPPED"), "the internal status is not for the customer");
        assertFalse(WhseDocuments.packingSlip(BRAND, CO, slip("SHIPPED", false), ZONE, "x").contains("To follow"));
        assertEquals("NOT PACKED", WhseDocuments.slipWatermark("PICKING"));
        assertEquals("CANCELLED", WhseDocuments.slipWatermark("CANCELLED"));
        assertNull(WhseDocuments.slipWatermark("PACKED"));
    }

    @Test
    void manifestAddsUpAndFlagsHazardousGoods() {
        String html = WhseDocuments.manifest(BRAND, CO, manifest("LOADING"), ZONE, "x");
        assertTrue(html.contains("Handle with care: Hazardous, Chilled, Fragile"));
        assertTrue(html.contains("26 Dec 2026 07:40"), "South African time");
        assertTrue(html.contains("Gate release"));
        assertEquals("NOT LOADED", WhseDocuments.manifestWatermark("OPEN"));
        assertNull(WhseDocuments.manifestWatermark("DISPATCHED"));
    }

    @Test
    @DisplayName("expired and held stock is on hand but not available")
    void statement() {
        String html = WhseDocuments.stockStatement(BRAND, CO, stock(), "x").replace(NBSP, ' ');
        assertTrue(html.contains("Total units</td><td class=\"n\">1 255</td><td class=\"n\">120</td><td class=\"n\">1 120</td>"), html.substring(html.indexOf("Total units")));
        assertTrue(html.contains("Expired</span>") && html.contains("On hold</span>"));
    }

    @Test
    @DisplayName("the label keeps every address line and says how many items are not listed")
    void labelText() {
        String html = WhseDocuments.packageLabel(label("PO-1", "Bay 3\nBasement\n1 Road\nRidge\nDurban\n4319", HAZARDOUS));
        assertTrue(html.contains("Durban, 4319"));
        assertTrue(html.contains("and 2 more items"));
        assertTrue(html.contains("HAZARDOUS"));
        assertTrue(html.contains("size: 100mm 150mm"));
    }
}
