package za.co.handyflow.platform.contracting.application.internal;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.Contract;
import za.co.handyflow.platform.contracting.domain.model.ContractParty;
import za.co.handyflow.platform.contracting.domain.model.ContractSignature;
import za.co.handyflow.platform.contracting.domain.model.ContractVerification;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The contract PDF through the real OpenHTMLtoPDF engine: it prints, and it says what it should (and nothing it should not). */
class ContractPdfGeneratorTest {

    ContractPdfGenerator gen = new ContractPdfGenerator(null, new HtmlPdfDocumentRenderer(), "https://app.example.com/");
    TenantId tenant = TenantId.generate();
    TenantDetails acme = new TenantDetails(tenant.getValue(), "Acme (Pty) Ltd", "acme", "4123456789", "011 555 0100", "contracts@acme.co.za",
            Map.of("street", "1 Main Road", "city", "Johannesburg", "postalCode", "2001"), null,
            null, null, null, null, null, null, null);

    Contract contract(String body) {
        return Contract.create(tenant, "CTR-2026-0001", "Service agreement", "SERVICE", body, null, UUID.randomUUID());
    }

    byte[] pdf(Contract c, List<ContractSignature> sigs) { return gen.generate(c, sigs, acme, "TEAL"); }

    void assertPdf(byte[] pdf) {
        assertNotNull(pdf);
        assertTrue(pdf.length > 1000, "a rendered contract is more than a stub");
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
    }

    String text(byte[] pdf) throws Exception {
        try (PDDocument d = Loader.loadPDF(pdf)) { return new PDFTextStripper().getText(d); }
    }

    int pages(byte[] pdf) throws Exception {
        try (PDDocument d = Loader.loadPDF(pdf)) { return d.getNumberOfPages(); }
    }

    ContractParty party(Contract c, String type, String role, String name, String company, String idNumber, int order) {
        ContractParty p = ContractParty.create(tenant, c.getId(), type, role, name, name.toLowerCase().replace(' ', '.') + "@example.com",
                "0821234567", company, order);
        c.getParties().add(p);
        return p;
    }

    Contract signedContract() {
        Contract c = contract("<h2>1. Payment</h2><p>Pay <strong>within 30 days</strong>.</p>");
        ContractParty a = party(c, "INTERNAL", "SUPPLIER", "Ann Supplier", null, null, 1);
        ContractParty b = party(c, "EXTERNAL", "CLIENT", "Bob Client", "Beta CC", null, 2);
        c.lockBody("a".repeat(64));
        c.send();
        a.markSigned("41.0.0.1", "Mozilla/5.0 (Windows NT 10.0) Chrome/131.0.0.0 Safari/537.36");
        b.markSigned("41.0.0.2", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) Version/18.1 Safari/604.1");
        c.markSigned();
        return c;
    }

    List<ContractSignature> signaturesOf(Contract c) {
        return c.getParties().stream().map(p -> ContractSignature.create(tenant, c.getId(), p.getId(), "hash", "4567",
                p.getSignIpAddress(), p.getSignUserAgent(), null, null)).toList();
    }

    // ── it prints ────────────────────────────────────────────────────────────

    @Test
    void rendersWithAndWithoutTenantDetails() {
        assertPdf(pdf(contract("<p>Hello <b>world</b></p><ul><li>One</li></ul>"), List.of()));
        assertPdf(gen.generate(contract("<p>Terms</p>"), List.of(), (TenantDetails) null, null));
    }

    @Test
    void rendersAnEmptyMissingOrHostileBody() {
        assertPdf(pdf(contract(""), List.of()));
        assertPdf(pdf(contract(null), List.of()));
        assertPdf(pdf(contract("<p>ok</p><script>alert(1)</script><img src=x onerror=alert(1)><table><tr><td>cell</td></tr></table>"), List.of()));
    }

    @Test
    void deeplyNestedAndUnevenMarkupStillPrints() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append("<div>");
        sb.append("deep text");
        for (int i = 0; i < 300; i++) sb.append("</div>");
        assertPdf(pdf(contract(sb.toString()), List.of()));
        assertPdf(pdf(contract("<table><tr><td colspan=\"2\">Wide</td></tr><tr><td>One</td></tr><tr><td>A</td><td>B</td><td>C</td></tr></table><table></table>"), List.of()));
    }

    @Test
    void aLongContractRunsToSeveralPages() throws Exception {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 300; i++) sb.append("<p>Clause ").append(i).append(": the parties agree to the terms set out in this paragraph.</p>");
        assertTrue(pages(pdf(contract(sb.toString()), List.of())) > 4);
    }

    // ── what it says ─────────────────────────────────────────────────────────

    @Test
    void theTenantIsTheLetterheadAndTheTermsKeepTheirFormatting() throws Exception {
        String body = "<h2>1. Payment</h2><p>Pay <strong>within 30 days</strong> of an <em>invoice</em>.</p>"
                + "<ul><li>First duty</li><li>Second duty<ul><li>Nested duty</li></ul></li></ul><ol><li>Step one</li></ol>"
                + "<table><thead><tr><th>Item</th><th>Price</th></tr></thead><tbody><tr><td>Widget</td><td>R 100.00</td></tr></tbody></table>"
                + "<blockquote>Quoted wording</blockquote>";
        String t = text(pdf(contract(body), List.of()));
        for (String s : List.of("Acme (Pty) Ltd", "VAT no. 4123456789", "1 Main Road, Johannesburg, 2001", "CTR-2026-0001", "Service agreement",
                "1. Payment", "within 30 days", "invoice", "Nested duty", "Step one", "Widget", "R 100.00", "Quoted wording"))
            assertTrue(t.contains(s), "missing: " + s + "\n" + t);
    }

    @Test
    void aDraftIsMarkedAndHasNoCertificate() throws Exception {
        Contract c = contract("<p>Terms</p>");
        party(c, "EXTERNAL", "CLIENT", "Ann Client", "Acme", null, 1);
        String t = text(pdf(c, List.of()));
        assertTrue(t.contains("Draft for review"));
        assertTrue(t.contains("Awaiting signature"), "the execution page has an empty block for each party");
        assertFalse(t.contains("Certificate of completion"));
        assertFalse(t.toLowerCase().contains("signed electronically on"), "an unsigned document must not say it was signed");
    }

    @Test
    void aSentContractShowsItIsNotYetConcluded() throws Exception {
        Contract c = contract("<p>Terms</p>");
        party(c, "EXTERNAL", "CLIENT", "Ann Client", "Acme", null, 1);
        c.lockBody("b".repeat(64));
        c.send();
        String t = text(pdf(c, List.of()));
        assertTrue(t.contains("Awaiting signatures"));
        assertTrue(t.contains("Certificate of completion"), "the record so far is shown once it is sent");
        assertTrue(t.contains("bbbbbbbb bbbbbbbb"), "the fingerprint, grouped for reading");
        assertTrue(t.contains("Not yet: 0 of 1 signed"));
    }

    @Test
    void aSignedContractCarriesTheCertificateAndVerificationCode() throws Exception {
        Contract c = signedContract();
        String t = text(pdf(c, signaturesOf(c)));
        assertTrue(t.contains("Certificate of completion"));
        assertTrue(t.contains("aaaaaaaa aaaaaaaa"));
        for (String s : List.of("Ann Supplier", "Bob Client", "Beta CC", "41.0.0.1", "41.0.0.2", "Chrome 131 on Windows", "Safari 18 on iPhone",
                "phone ending 4567", "app.example.com/verify-contract", ContractVerification.display(c.getVerifyCode())))
            assertTrue(t.contains(s), "missing: " + s + "\n" + t);
        assertTrue(t.contains("Acme (Pty) Ltd"), "the internal party without a company is shown as the tenant");
    }

    @Test
    void theLegalWordingIsFactualAndNamesTheLimits() throws Exception {
        Contract c = signedContract();
        String t = text(pdf(c, signaturesOf(c))).replaceAll("\\s+", " ");
        assertTrue(t.contains("Electronic Communications and Transactions Act 25 of 2002"));
        assertTrue(t.contains("not advanced electronic signatures"));
        assertTrue(t.contains("Schedule 2"));
        assertTrue(t.contains("Protection of Personal Information Act 4 of 2013"));
        assertFalse(t.toLowerCase().contains("legally binding"), "the PDF never claims a contract is binding");
        assertFalse(t.toLowerCase().contains("ecta compliant"));
    }

    @Test
    void aContractNeedingAnotherSignatureSaysThisRecordDoesNotReplaceIt() throws Exception {
        Contract c = signedContract();
        c.setRequiredSigningMethod("WET_INK");
        String t = text(pdf(c, signaturesOf(c))).replaceAll("\\s+", " ");
        assertTrue(t.contains("Handwritten signature required"));
        assertTrue(t.contains("does not replace it"));
    }

    @Test
    void identityNumbersArePartlyHiddenButCompanyNumbersAreNot() {
        assertEquals("ID no. •••••••••9087", ContractDocumentHtml.identityLine("8001015009087"));
        assertEquals("Reg. no. 2009/014523/08", ContractDocumentHtml.identityLine("2009/014523/08"));
    }

    @Test
    void valueIsShownAsRecorded() throws Exception {
        Contract c = contract("<p>Terms</p>");
        c.setValueAmount(new java.math.BigDecimal("12345.5"));
        assertTrue(text(pdf(c, List.of())).contains("R 12,345.50"));
    }

    @Test
    void aForgedSignatureImageIsNotPrinted() {
        assertNull(ContractPdfGenerator.safeSignature("data:image/svg+xml;base64,PHN2Zz48L3N2Zz4="));
        assertNull(ContractPdfGenerator.safeSignature("https://evil.example/x.png"));
        assertNull(ContractPdfGenerator.safeSignature("data:image/png;base64,bm90IGFuIGltYWdl"));
    }

    @Test
    void theDownloadNameIsReadable() {
        Contract c = Contract.create(tenant, "CTR-2026-0001", "Supply: \"Phase 2\" / Gauteng", "SUPPLY", "<p>x</p>", null, UUID.randomUUID());
        assertEquals("CTR-2026-0001 Supply Phase 2 Gauteng.pdf", ContractPdfGenerator.fileName(c));
    }
}
