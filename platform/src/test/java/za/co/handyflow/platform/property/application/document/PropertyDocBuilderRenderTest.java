package za.co.handyflow.platform.property.application.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Alloc;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Landlord;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Lessee;
import za.co.handyflow.platform.property.dto.DepositDtos.*;
import za.co.handyflow.platform.property.dto.LedgerDtos.ArrearsRow;
import za.co.handyflow.platform.property.dto.LedgerDtos.TxRow;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What the builder produces must print through the real templates, with and without bank details. */
class PropertyDocBuilderRenderTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();
    private final DocumentBranding brand = DocumentBranding.of("Sunrise", "TEAL", null, null, false);
    private final Instant now = Instant.parse("2026-12-19T10:00:00Z");
    private final Lessee t = new Lessee("Thandi <b>M</b>", "Sunrise / 1A", "A1B2C3", List.of("Unit 1A"));
    private final Landlord withBank = new Landlord("Sunrise", "Sunrise Holdings (Pty) Ltd", List.of("1 Main Rd"), "4123456789", "FNB", null, "6280", "250655", "Call us");
    private final Landlord noBank = new Landlord("Sunrise", null, List.of(), null, null, null, null, null, "Call us");

    private String text(String template, Landlord l, Object doc) throws Exception {
        String html = renderer.html(template, Map.of("doc", doc, "co", l.company(), "brand", brand));
        assertFalse(html.contains("<b>M</b>"), "tenant text must be escaped");
        byte[] pdf = renderer.pdf(template, Map.of("doc", doc, "co", l.company(), "brand", brand));
        try (var p = Loader.loadPDF(pdf)) { return new PDFTextStripper().getText(p); }
    }

    private TxRow charge() {
        return new TxRow(UUID.randomUUID(), "CHARGE", "RENT", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), "Rent: December 2026", null, null, d("1000.00"), d("0.00"),
                d("1000.00"), d("0"), d("1000.00"), false, null, "TI-2026-00001", d("1000.00"));
    }

    @Test void statementPrintsWithAndWithoutBank() throws Exception {
        for (Landlord l : List.of(withBank, noBank)) {
            var doc = PropertyDocBuilder.statement(l, t, List.of(charge()), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19), 0, LocalDate.of(2026, 12, 19), d("500.00"), d("0"), now);
            assertTrue(text("property-statement", l, doc).contains("R1,000.00"));
        }
    }

    @Test void receiptPrints() throws Exception {
        var doc = PropertyDocBuilder.receipt(withBank, t, UUID.randomUUID(), LocalDate.of(2026, 12, 3), d("1000.00"), "EFT", "REF1",
                List.of(new Alloc("TI-2026-00001", "Rent", LocalDate.of(2026, 12, 1), d("1000.00"), d("1000.00"), d("0.00"))), d("0"), d("0"), now);
        assertTrue(text("property-receipt", withBank, doc).contains("R1,000.00"));
    }

    @Test void invoicePrintsWithAndWithoutBank() throws Exception {
        for (Landlord l : List.of(withBank, noBank))
            assertTrue(text("property-tax-invoice", l, PropertyDocBuilder.invoice(l, t, null, charge(), "Dec 2026", "86 m2", now)).contains("R1,000.00"));
    }

    @Test void depositAndNoticePrint() throws Exception {
        var s = new DepositStatement(UUID.randomUUID(), "Thandi", "1A", d("8500"), d("8500.00"), d("36.10"), d("850.00"), d("7686.10"), "HELD", LocalDate.of(2027, 2, 28),
                LocalDate.of(2027, 3, 21), false, List.of(new DeductionResponse(UUID.randomUUID(), "Wall", "Damage", "IN-1 P1", d("850.00"))),
                List.of(new InterestMonth("Jan 2027", d("5"), d("36.10"), d("8536.10"))), null, List.of());
        assertTrue(text("property-deposit-statement", withBank, PropertyDocBuilder.deposit(withBank, t, s, now)).contains("R7,686.10"));
        var n = new NoticeResponse(UUID.randomUUID(), "CPA_EXPIRY", "NT-2026-00001", LocalDate.of(2026, 12, 1), "EMAIL", LocalDate.of(2027, 2, 28), null, null, "IN_WINDOW", null, d("9180.00"), null, "GIVEN", null);
        assertTrue(text("property-notice", withBank, PropertyDocBuilder.expiryNotice(withBank, t, n, LocalDate.of(2027, 2, 28), d("8500.00"), null, now)).contains("R9,180.00"));
        var b = new NoticeResponse(UUID.randomUUID(), "BREACH", "NT-2026-00002", LocalDate.of(2026, 12, 1), "EMAIL", null, null, null, null, LocalDate.of(2026, 12, 30), null, "Loud music", "GIVEN", null);
        assertTrue(text("property-notice", withBank, PropertyDocBuilder.breachNotice(withBank, t, b, now)).contains("Loud music"));
    }

    @Test void arrearsReportPrints() throws Exception {
        var rows = List.of(new ArrearsRow(UUID.randomUUID(), "Thandi", "Sunrise / 1A", null, d("2150.00"), d("386.40"), 40, "D31_60"));
        assertTrue(text("property-report", withBank, PropertyDocBuilder.arrears(withBank, rows, LocalDate.of(2026, 12, 19), now)).contains("R2,150.00"));
    }
}
