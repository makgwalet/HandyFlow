package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.DisbursementView;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.LineView;
import za.co.handyflow.platform.complianceservices.dto.QuoteDtos.QuoteView;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Prints the real HTML through the real engine, then reads the text back out of the PDF. */
class CsDocumentsRenderTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);
    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();
    private final CsDocumentHtml.Letterhead from = CsDocumentHtml.Letterhead.of(DocumentBranding.of("Dube Accounting & Tax", null, null, null, true), "info@dube.example  ·  VAT 4123456789");

    private static String text(byte[] pdf) throws Exception {
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            return new org.apache.pdfbox.text.PDFTextStripper().getText(doc).replaceAll("\\s+", " ");
        }
    }

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private QuoteView quote(String status, String notes) {
        LineView line = new LineView(UUID.randomUUID(), "VAT201", "Monthly VAT returns", 1, "FIXED", "12 months of VAT201 returns", d("12"), d("48"), d("10"), false, d("5"),
                d("6000.00"), d("300.00"), d("5700.00"), d("120.00"), d("873.00"), d("6693.00"), List.of(), List.of(), List.of(new DisbursementView("CIPC fee", d("120.00"), false)));
        return new QuoteView(UUID.randomUUID(), UUID.randomUUID(), "Acme", "Q-00012", "Annual compliance", status, 3, "ZAR", TODAY.plusDays(14), notes, "Payable monthly in advance.",
                "PRACTICE_OWNER", d("20"), d("5700.00"), d("300.00"), d("120.00"), d("873.00"), d("15"), d("6693.00"), UUID.randomUUID(),
                UUID.randomUUID(), null, UUID.randomUUID(), null, "SECRET INTERNAL APPROVAL NOTE", "EXCEPTION REASON", null, null, null, null, null, null, List.of(line), "basis");
    }

    @Test
    @DisplayName("the quote PDF shows what the client needs and none of the internals")
    void quotePdf() throws Exception {
        String html = CsDocumentHtml.page(from, "Quote", "Q-00012", "Prepared for Acme", CsQuoteHtml.watermark("APPROVED"), CsQuoteHtml.html(quote("APPROVED", "Thank you"), "Acme (Pty) Ltd", "2019/123456/07"));
        String t = text(renderer.print(html));
        assertThat(t).contains("Dube Accounting").contains("Q-00012").contains("Monthly VAT returns").contains("R 5,700.00").contains("R 6,693.00")
                .contains("CIPC fee").contains("Payable monthly in advance").contains("Page 1 of 1").contains("Fingerprint");
        assertThat(t).doesNotContain("SECRET INTERNAL").doesNotContain("EXCEPTION REASON").doesNotContain("PRACTICE_OWNER").doesNotContain("complexity").doesNotContain("DRAFT");
    }

    @Test
    @DisplayName("an unapproved quote is watermarked DRAFT, an approved one is not")
    void watermarks() throws Exception {
        assertThat(CsQuoteHtml.watermark("DRAFT")).isEqualTo("DRAFT");
        assertThat(CsQuoteHtml.watermark("PENDING_APPROVAL")).isEqualTo("DRAFT");
        assertThat(CsQuoteHtml.watermark("APPROVED")).isNull();
        assertThat(CsQuoteHtml.watermark("ACCEPTED")).isNull();
        String html = CsDocumentHtml.page(from, "Quote", "Q-1", null, "DRAFT", CsQuoteHtml.html(quote("DRAFT", null), "Acme", null));
        assertThat(text(renderer.print(html))).contains("DRAFT");
    }

    @Test
    @DisplayName("text typed by people cannot break the page or inject markup")
    void escapesEverything() throws Exception {
        String html = CsDocumentHtml.page(from, "Quote", "Q-9", null, null, CsQuoteHtml.html(quote("APPROVED", "<script>alert(1)</script> & \"quotes\""), "<b>Evil</b> Ltd", null));
        assertThat(html).doesNotContain("<script>").doesNotContain("<b>Evil");
        assertThat(text(renderer.print(html))).contains("<script>alert(1)</script>").contains("<b>Evil</b> Ltd");
    }

    @Test
    @DisplayName("a long quote runs onto more pages and the footer counts them")
    void manyLines() throws Exception {
        QuoteView q = quote("APPROVED", null);
        List<LineView> many = new java.util.ArrayList<>();
        for (int i = 0; i < 70; i++) many.add(q.lines().get(0));
        QuoteView big = new QuoteView(q.id(), q.clientId(), q.clientName(), q.quoteNumber(), q.title(), q.status(), q.priceBookVersion(), q.currency(), q.validUntil(), q.notes(),
                q.terms(), q.requiredApprover(), q.maxDiscountPct(), q.professional(), q.discountTotal(), q.disbursements(), q.vat(), q.vatRatePct(), q.total(), q.createdBy(),
                q.submittedBy(), q.submittedAt(), q.approvedBy(), q.approvedAt(), q.approvalNote(), q.approvalExceptionReason(), q.sentAt(), q.decidedBy(), q.decidedAt(),
                q.decisionNote(), q.withdrawnReason(), q.createdAt(), many, q.approvalBasis());
        byte[] pdf = renderer.print(CsDocumentHtml.page(from, "Quote", "Q-00012", null, null, CsQuoteHtml.html(big, "Acme", null)));
        try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) { assertThat(doc.getNumberOfPages()).isGreaterThan(1); }
        assertThat(text(pdf)).contains("of " + 2).as("page count in footer");
    }

    @Test
    @DisplayName("the status report says late, expiring and outstanding in plain words")
    void statusReport() throws Exception {
        String html = CsDocumentHtml.page(from, "Compliance status", "As at 21 Dec 2026", "Acme", null, CsStatusReportHtml.html("Acme (Pty) Ltd", "2019/123456/07", TODAY,
                List.of(new CsStatusReportHtml.Registration("SARS", "VAT_REGISTRATION", "4123456789", "ACTIVE", null),
                        new CsStatusReportHtml.Registration("CIDB", "GRADE", "G-1", "ACTIVE", TODAY.plusDays(10)),
                        new CsStatusReportHtml.Registration("COIDA", "LETTER_OF_GOOD_STANDING", "L-1", "ACTIVE", TODAY.minusDays(3))),
                List.of(new CsStatusReportHtml.Deadline("VAT201 for November", TODAY.minusDays(1)), new CsStatusReportHtml.Deadline("EMP201 for December", TODAY.plusDays(18))),
                List.of(new CsStatusReportHtml.Request("Bank statements", TODAY.minusDays(5)))));
        String t = text(renderer.print(html));
        assertThat(t).contains("Late by 1 day").contains("In 18 days").contains("Expired 18 Dec 2026").contains("Expires 31 Dec 2026 (10 days)").contains("No expiry")
                .contains("Vat registration").contains("Bank statements").contains("1 late deadline(s), 2 registration(s) expired or expiring, 1 document(s) outstanding");
        assertThat(t).doesNotContain("VAT_REGISTRATION").doesNotContain("LETTER_OF_GOOD_STANDING");
    }

    @Test
    @DisplayName("an empty status report still prints, with friendly empty lines")
    void emptyReport() throws Exception {
        String t = text(renderer.print(CsDocumentHtml.page(from, "Compliance status", "As at x", null, null, CsStatusReportHtml.html("Acme", null, TODAY, List.of(), List.of(), List.of()))));
        assertThat(t).contains("No registrations are recorded yet").contains("Nothing is due in this period").contains("Nothing is outstanding");
    }

    @Test
    @DisplayName("expiry and due wording by day")
    void wording() {
        assertThat(CsStatusReportHtml.expiryText(TODAY, TODAY)).isEqualTo("Expires today");
        assertThat(CsStatusReportHtml.expiryText(TODAY.plusDays(1), TODAY)).isEqualTo("Expires 22 Dec 2026 (1 day)");
        assertThat(CsStatusReportHtml.expiryText(TODAY.plusDays(61), TODAY)).startsWith("Valid to");
        assertThat(CsStatusReportHtml.expiryClass(TODAY.plusDays(61), TODAY)).isEqualTo("ok");
        assertThat(CsStatusReportHtml.dueText(TODAY, TODAY)).isEqualTo("Due today");
        assertThat(CsStatusReportHtml.dueText(TODAY.minusDays(2), TODAY)).isEqualTo("Late by 2 days");
    }

    @Test
    @DisplayName("helpers: raw codes become words, bad file names are cleaned, escaping is complete")
    void helpers() {
        assertThat(CsDocumentHtml.nice("PENDING_REVIEW")).isEqualTo("Pending review");
        assertThat(CsDocumentHtml.nice(null)).isEqualTo("—");
        assertThat(CsDocumentHtml.e("<a href=\"x\">&'")).isEqualTo("&lt;a href=&quot;x&quot;&gt;&amp;&#39;");
        assertThat(CsClientDocumentService.safe("Quote Q-1 Acme/Co: \"A&B\"")).isEqualTo("Quote Q-1 AcmeCo AB");
        assertThat(CsClientDocumentService.safe("///")).isEqualTo("Document");
        assertThat(CsDocumentHtml.money(new BigDecimal("1234567.5"))).isEqualTo("R 1,234,567.50");
    }

    @Test
    @DisplayName("the tender summary prints with plain-word statuses")
    void tenderSummary() throws Exception {
        var print = new ClientTenderSummaryHtml.Print(from, "Acme", "CTND-00001", "Municipal Road Upgrade", "IN_PREPARATION", "City of Cape Town", "CCT-45", "1 Feb 2027", "—", "R 12,500,000.00", "CE",
                List.of(new ClientTenderSummaryHtml.Requirement("Valid CSD registration", "COMPLIANCE", "PENDING_REVIEW"), new ClientTenderSummaryHtml.Requirement("Tax clearance", "COMPLIANCE", "MET")),
                List.of(new ClientTenderSummaryHtml.Person("Thandi Nkosi", "E-001", "Project Manager")), null);
        String t = text(renderer.print(CsDocumentHtml.page(from, "Tender summary", "CTND-00001", null, null, ClientTenderSummaryHtml.html(print))));
        assertThat(t).contains("In preparation").contains("Pending review").contains("Thandi Nkosi").contains("Municipal Road Upgrade").doesNotContain("PENDING_REVIEW").doesNotContain("do not send it");
    }
}
