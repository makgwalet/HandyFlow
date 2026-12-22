package za.co.handyflow.platform.hr.application.internal;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Employer;
import za.co.handyflow.platform.hr.application.internal.HrDocumentKit.Item;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrPayRun;
import za.co.handyflow.platform.hr.domain.model.HrPayslip;
import za.co.handyflow.platform.hr.dto.LeaveBalanceResponse;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Certificate;
import za.co.handyflow.platform.hr.dto.TaxCertificateDtos.Line;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The four HR documents: what they print, what they leave out, and that each one prints to a PDF with the real renderer. */
class HrDocumentsTest {

    private static final TenantId TENANT = TenantId.of(UUID.randomUUID());
    private final HtmlPdfDocumentRenderer renderer = new HtmlPdfDocumentRenderer();
    private final DocumentBranding brand = DocumentBranding.of("Acme (Pty) Ltd", "TEAL", null, null, true);
    private final Employer employer = new Employer("Acme (Pty) Ltd", List.of("12 Mining Road, Germiston, 1401"), "Tel 011 555 0100",
            "7123456789", "L123456789", "U123456789");

    // ── Kit ──────────────────────────────────────────────────────────────────────

    @Test
    void textIsEscaped() {
        assertThat(HrDocumentKit.esc("<b>\"Tom & Jerry's\"</b>")).isEqualTo("&lt;b&gt;&quot;Tom &amp; Jerry&#39;s&quot;&lt;/b&gt;");
        assertThat(HrDocumentKit.esc("a\u0007b")).isEqualTo("ab");
    }

    @Test
    void idAndAccountNumbersAreMasked() {
        assertThat(HrDocumentKit.maskId("8605140123082")).isEqualTo("860514 ••••• 82");
        assertThat(HrDocumentKit.maskTail("62012344471")).isEqualTo("•••• 4471");
        assertThat(HrDocumentKit.maskTail(null)).isNull();
    }

    @Test
    void statutoryLineShowsWhatIsSet() {
        assertThat(employer.statutoryLine()).isEqualTo("PAYE 7123456789  ·  UIF U123456789");
        assertThat(Employer.named("X").statutoryLine()).isNull();
    }

    // ── Payslip ──────────────────────────────────────────────────────────────────

    private HrPayRun run() {
        return HrPayRun.create(TENANT, "PR-2026-11-001", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 25), 2027);
    }

    private HrEmployee employee() {
        HrEmployee e = HrEmployee.create(TENANT, "EMP-0042", "Lerato", "Dlamini", LocalDate.of(2021, 3, 1), "PERMANENT", new BigDecimal("30000"), "MONTHLY");
        e.setIdNumber("8605140123082");
        e.setTaxNumber("0123456789");
        e.setJobTitle("Site Supervisor");
        e.setBankName("FNB");
        e.setBankAccountNumber("62012344471");
        return e;
    }

    private HrPayslip slip(HrPayRun run, HrEmployee e) {
        HrPayslip s = HrPayslip.create(TENANT, run.getId(), e.getId(), new BigDecimal("30000.00"), BigDecimal.ZERO, new BigDecimal("3120.00"), new BigDecimal("2400.00"));
        s.setOvertimeAmount(new BigDecimal("2340.00"));
        s.applyCalculations(new BigDecimal("4681.00"), new BigDecimal("177.12"), new BigDecimal("177.12"), new BigDecimal("323.40"),
                new BigDecimal("388080.00"), new BigDecimal("80224.80"), new BigDecimal("17820.00"), 2027);
        s.setYtdGross(new BigDecimal("258680.00"));
        s.setYtdPaye(new BigDecimal("42129.00"));
        s.setYtdUif(new BigDecimal("1416.96"));
        return s;
    }

    @Test
    void payslipLeavesOutZeroRowsAndMasksPersonalNumbers() {
        HrPayRun run = run();
        HrEmployee e = employee();
        PayslipDocument.Print p = PayslipPdfGenerator.print(slip(run, e), e, run,
                List.of(new LeaveBalanceResponse(UUID.randomUUID(), "ANNUAL", 2026, new BigDecimal("15"), new BigDecimal("3.5"), BigDecimal.ZERO, new BigDecimal("11.5"))),
                LocalDate.of(2026, 12, 7));

        assertThat(p.earnings()).extracting(Item::label).containsExactly("Basic salary", "Overtime");
        assertThat(p.deductions()).extracting(Item::label).containsExactly("PAYE (income tax)", "UIF (employee 1%)", "Retirement fund", "Medical aid");
        assertThat(p.idMasked()).isEqualTo("860514 ••••• 82");
        assertThat(p.bankLine()).isEqualTo("FNB  •••• 4471");
        assertThat(p.leave()).extracting(Item::amount).containsExactly("11.5 days");
        assertThat(p.netPay()).isEqualTo("R\u00a021\u00a0961.88");

        String html = PayslipDocument.html(p, brand, employer);
        assertThat(html).contains("PAYE 7123456789").contains("12 Mining Road").doesNotContain("Travel allowance").doesNotContain("8605140123082");
        // The run is still a draft, so the payslip says so.
        assertThat(html).contains("class=\"watermark\">DRAFT<");
    }

    @Test
    void payslipEscapesWhatPeopleTyped() {
        HrPayRun run = run();
        HrEmployee e = HrEmployee.create(TENANT, "E1", "<script>alert(1)</script>", "X", LocalDate.of(2021, 3, 1), "PERMANENT", new BigDecimal("1000"), "MONTHLY");
        String html = PayslipDocument.html(PayslipPdfGenerator.print(slip(run, e), e, run, List.of(), null), brand, employer);
        assertThat(html).doesNotContain("<script>").contains("&lt;script&gt;");
    }

    @Test
    void periodTitleAndTaxYear() {
        assertThat(PayslipDocument.periodTitle(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30))).isEqualTo("November 2026");
        assertThat(PayslipDocument.periodTitle(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 7))).isEqualTo("1 Nov 2026 – 7 Nov 2026");
        assertThat(PayslipDocument.taxYearLabel(2027)).isEqualTo("2026/27");
        assertThat(PayslipPdfGenerator.frequency("BI_WEEKLY")).isEqualTo("Fortnightly");
    }

    @Test
    void payslipPrintsToAPdf() throws Exception {
        HrPayRun run = run();
        HrEmployee e = employee();
        String html = PayslipDocument.html(PayslipPdfGenerator.print(slip(run, e), e, run, List.of(), null), brand, employer);
        String text = text(renderer.pdf("hr-document", Map.of("html", html)));
        assertThat(text).containsIgnoringCase("Net pay").contains("Lerato Dlamini").contains("Total earnings");
    }

    // ── Letter ───────────────────────────────────────────────────────────────────

    private LetterDocument.Print letter(boolean ack, String status) {
        String body = "7 December 2026\n\nPRIVATE AND CONFIDENTIAL\nTo: Lerato Dlamini (EMP-0042)\n\nYou are required to attend a hearing.\n\n"
                + "The allegations are:\n1. First.\n2. Second.\n\n\nAcme (Pty) Ltd\nHuman Resources";
        return new LetterDocument.Print("LTR-1", LocalDate.of(2026, 12, 7), "Notice of hearing", body, "Lerato Dlamini", "EMP-0042",
                "Site Supervisor", true, "Ayanda Khumalo", "HR Manager", ack, status);
    }

    @Test
    void letterDropsWhatThePageAlreadyShows() {
        String body = LetterDocument.withoutRepeats(letter(false, "ISSUED").body(), letter(false, "ISSUED"), "Acme (Pty) Ltd");
        assertThat(body).doesNotContain("7 December 2026").doesNotContain("PRIVATE AND CONFIDENTIAL").doesNotContain("To: Lerato")
                .doesNotContain("Human Resources").contains("You are required to attend a hearing.").contains("2. Second.");
    }

    @Test
    void letterHasSignatureAndReceiptWhenAskedFor() {
        String withAck = LetterDocument.html(letter(true, "ISSUED"), brand, employer);
        assertThat(withAck).contains("Acknowledgement of receipt").contains("Ayanda Khumalo").contains("receipt only");
        assertThat(LetterDocument.html(letter(false, "ISSUED"), brand, employer)).doesNotContain("Acknowledgement of receipt");
        assertThat(LetterDocument.html(letter(false, "VOID"), brand, employer)).contains("class=\"watermark\">VOID<");
    }

    @Test
    void capitalsOnTheirOwnAreHeadings() {
        assertThat(LetterDocument.isCapitals("CERTIFICATE OF SERVICE")).isTrue();
        assertThat(LetterDocument.isCapitals("To: Lerato")).isFalse();
        assertThat(LetterDocument.body("CERTIFICATE OF SERVICE\n\nText")).contains("<p class=\"para strong\">CERTIFICATE OF SERVICE</p>");
    }

    @Test
    void oldLetterheadCallStillPrints() throws Exception {
        byte[] pdf = new LetterPdfGenerator().generate("Acme (Pty) Ltd", "LTR-2", LocalDate.of(2026, 12, 7), "Confirmation of employment", "Body text.");
        assertThat(text(pdf)).contains("Confirmation of employment").contains("LTR-2");
    }

    // ── EMP201 ───────────────────────────────────────────────────────────────────

    private Emp201Document.Print emp201(String status, boolean overdue, BigDecimal eti) {
        return new Emp201Document.Print(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 7), status, overdue,
                "PR-2026-11-001", 38, new BigDecimal("142318.50"), new BigDecimal("11842.10"), new BigDecimal("12474.36"), eti, BigDecimal.ZERO,
                new BigDecimal("162134.96"), null, null, null, null, LocalDate.of(2026, 12, 7));
    }

    @Test
    void emp201PrintsNoBankAccountAndPointsToThePrn() {
        String html = Emp201Document.html(emp201("DRAFT", false, BigDecimal.ZERO), brand, employer);
        assertThat(html).doesNotContain("4048685083").doesNotContain("632005").contains("payment reference number (PRN)")
                .contains("L123456789").doesNotContain(">ETI<");
        assertThat(Emp201Document.html(emp201("SUBMITTED", true, new BigDecimal("4500")), brand, employer))
                .contains(">ETI<").contains("is not marked as paid");
    }

    @Test
    void emp201PrintsToAPdf() throws Exception {
        assertThat(text(renderer.pdf("hr-document", Map.of("html", Emp201Document.html(emp201("PAID", false, BigDecimal.ZERO), brand, employer)))))
                .containsIgnoringCase("Payable to SARS").contains("November 2026");
    }

    // ── Tax certificate ──────────────────────────────────────────────────────────

    private Certificate certificate(String type, String status) {
        return new Certificate(UUID.randomUUID(), 2027, "ANNUAL", UUID.randomUUID(), "EMP-1", "Jane Dlamini", "8001015009087", "0123456789",
                "712345678920270200000000000001", type, 1, status, status, LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28), 12, Instant.now(),
                null, "Wrong amount", null,
                List.of(new Line("3601", "Income: salary or wages", new BigDecimal("360000.00")), new Line("3699", "Gross employment income (taxable)", new BigDecimal("360000.00")),
                        new Line("4102", "PAYE", new BigDecimal("56172.00"))), List.of(), null, null);
    }

    @Test
    void certificateShowsTypeCodesAndCancellation() {
        String it3a = TaxCertificateDocument.html(certificate("IT3A", "ISSUED"), brand, employer);
        assertThat(it3a).contains("IT3(a)").contains("PAYE reference · 2020").contains(">3699<");
        String cancelled = TaxCertificateDocument.html(certificate("IRP5", "CANCELLED"), brand, employer);
        assertThat(cancelled).contains("class=\"watermark\">CANCELLED<").contains("Wrong amount");
    }

    @Test
    void certificatePrintsToAPdf() throws Exception {
        byte[] pdf = new TaxCertificatePdfGenerator().generate(certificate("IRP5", "ISSUED"), "Acme (Pty) Ltd", "7123456789");
        assertThat(new String(pdf, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");
        assertThat(text(pdf)).contains("IRP5").contains("3601").contains("Jane Dlamini");
    }

    private static String text(byte[] pdf) throws Exception {
        try (PDDocument d = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(d);
        }
    }
}
