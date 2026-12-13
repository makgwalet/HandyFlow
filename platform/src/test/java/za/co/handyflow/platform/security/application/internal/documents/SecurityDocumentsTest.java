package za.co.handyflow.platform.security.application.internal.documents;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.security.application.internal.documents.SecDocModels.*;
import za.co.handyflow.platform.security.dto.GuardAttendanceReport;
import za.co.handyflow.platform.security.dto.IncidentCaseDtos.EventItem;
import za.co.handyflow.platform.security.dto.IncidentResponse;
import za.co.handyflow.platform.security.dto.MonthlySummaryReport;
import za.co.handyflow.platform.security.dto.SiteAccessReport;
import za.co.handyflow.platform.security.dto.SiteCoverageReport;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Pure tests of the Security documents: content rules, escaping, company time, and that the HTML is well formed. */
class SecurityDocumentsTest {

    static final ZoneId JHB = ZoneId.of("Africa/Johannesburg");
    static final String EVIL = "<script>alert('x')</script> & \"Q\"";

    static Ctx ctx() {
        Company co = new Company("Acme Guarding <Pty> Ltd", List.of("1 Main Road", "Sandton 2196"), List.of("Tel 011 000 0000"), List.of("VAT 4000000000"));
        return new Ctx(DocumentBranding.of(co.name(), "TEAL", null, null, false), co, JHB, Instant.parse("2026-12-13T15:42:00Z"), LocalDate.of(2026, 12, 13));
    }

    static IncidentResponse incident(String severity, String status, String description) {
        return new IncidentResponse(UUID.fromString("7c3e91a4-5b2d-4e8f-9a01-2b3c4d5e6f70"), UUID.randomUUID(), "Site " + EVIL, null, UUID.randomUUID(),
                "Guard " + EVIL, "Title " + EVIL, description, severity, status, "THEFT", null, null,
                null, null, Instant.parse("2026-12-11T00:30:00Z"), Instant.parse("2026-12-11T00:30:00Z"));
    }

    static List<String> everyDocument() {
        Ctx c = ctx();
        List<String> out = new ArrayList<>();
        out.add(SecurityDocuments.incident(c, incident("HIGH", "OPEN", "Line one " + EVIL + "\n\nLine two"), EVIL,
                List.of(new EventItem(UUID.randomUUID(), "NOTE", null, EVIL, EVIL, Instant.parse("2026-12-11T00:40:00Z"))), List.of(EVIL)));
        out.add(SecurityDocuments.firearm(c, firearm("LOST"), List.of(custody(EVIL))));
        out.add(SecurityDocuments.payStatement(c, new PayGuard(EVIL, EVIL, EVIL, EVIL), new PayPeriod(EVIL, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15), "DRAFT"),
                List.of(new PayLine(LocalDate.of(2026, 11, 2), "REGULAR", EVIL, new BigDecimal("11"), 2970, 32670))));
        out.add(SecurityDocuments.siteCoverage(c, new SiteCoverageReport(UUID.randomUUID(), EVIL, "2026-11", 10, 9, 1, 0, 0, 110, 90, 10, 9, 1, 50, 1, Map.of(EVIL, 1L))));
        out.add(SecurityDocuments.guardAttendance(c, new GuardAttendanceReport(UUID.randomUUID(), EVIL, "2026-11", 10, 9, 1, 0, 0, 99, 90, 40, 0,
                List.of(new GuardAttendanceReport.SiteAttendance(UUID.randomUUID(), EVIL, 10, 9, 1, 0, 99)))));
        out.add(SecurityDocuments.monthlySummary(c, new MonthlySummaryReport(UUID.randomUUID(), "2026-11", 10, 9, 1, 0, 99, 90, 0, Map.of(), 3,
                List.of(new MonthlySummaryReport.SiteSummary(UUID.randomUUID(), EVIL, 10, 9, 1, 0, 99, 90, 0)))));
        QrLabel label = new QrLabel(1, EVIL, EVIL, EVIL, "data:image/png;base64,iVBORw0KGgo=", true);
        out.add(SecurityDocuments.checkpointLabel(c, label));
        out.add(SecurityDocuments.checkpointSheet(c, EVIL, List.of(label, label, label)));
        out.add(SecurityDocuments.cpVetting(c, new Principal(EVIL, EVIL, "HIGH", "VETTED", true),
                List.of(new Vetting("PEP_CHECK", "HIT", EVIL, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 1), EVIL)), new Declined(LocalDate.of(2026, 2, 1), EVIL)));
        out.add(SecurityDocuments.siteAccess(c, new SiteAccessReport(UUID.randomUUID(), EVIL, "2026-11", 1, 0, 0, 1, Map.of(EVIL, 1L),
                List.of(new SiteAccessReport.EntryLine("VISITOR", EVIL, EVIL, EVIL, EVIL, Instant.parse("2026-11-02T05:00:00Z"), null, "OVERSTAYED")))));
        return out;
    }

    static Firearm firearm(String status) {
        return new Firearm("SER123", "HANDGUN", "Make " + EVIL, "9mm", "LIC-1", LocalDate.of(2023, 1, 1), LocalDate.of(2027, 1, 1), false,
                status, null, null, null, null, Instant.parse("2026-12-12T19:30:00Z"), Instant.parse("2026-12-13T19:30:00Z"), true, EVIL);
    }

    static Custody custody(String reason) {
        return new Custody(Instant.parse("2026-12-01T15:52:00Z"), "RETURN", "Thabo", "3104552", "Andile", "9mm × 28", reason, "Fired");
    }

    @Test void everyDocumentEscapesWhatPeopleTyped() {
        for (String html : everyDocument()) {
            assertFalse(html.contains("<script"), "raw markup from data reached the page");
            assertTrue(html.contains("&lt;script&gt;"), "the text is still shown, escaped");
            assertFalse(html.contains("\"Q\""));
        }
    }

    @Test void everyDocumentIsWellFormedXml() throws Exception {
        var f = DocumentBuilderFactory.newInstance();
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
        f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        for (String html : everyDocument()) {
            f.newDocumentBuilder().parse(new ByteArrayInputStream(html.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test void everyDocumentUsesOnlyCharactersTheEmbeddedFontHas() {
        // Liberation Sans covers Latin-1 and WGL4 punctuation; ticks, crosses and emoji print blank.
        for (String html : everyDocument()) {
            html.chars().filter(ch -> ch > 0xFF).forEach(ch ->
                    assertTrue(ch == 0x2013 || ch == 0x2014 || ch == 0x2192 || ch == 0x00D7 || ch == 0x2019,
                            "character U+" + Integer.toHexString(ch) + " may not be in Liberation Sans"));
        }
    }

    @Test void everyPageCarriesCompanyReferenceIssueTimeAndFingerprintInTheFooter() {
        for (String html : everyDocument()) {
            int foot = html.indexOf("<div id=\"run-foot\">");
            assertTrue(foot > 0);
            String footer = html.substring(foot, html.indexOf("</div>", foot));
            assertTrue(footer.contains("Acme Guarding &lt;Pty&gt; Ltd"));
            assertTrue(footer.contains("Issued 13 Dec 2026, 17:42 SAST"), "issue time is company time, not UTC");
            assertTrue(footer.matches("(?s).*Document fingerprint [0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4} [0-9A-F]{4}.*"));
        }
    }

    @Test void theFingerprintChangesWhenTheContentChanges() {
        String a = SecurityDocuments.incident(ctx(), incident("LOW", "OPEN", "one"), null, List.of(), List.of());
        String b = SecurityDocuments.incident(ctx(), incident("LOW", "OPEN", "two"), null, List.of(), List.of());
        assertNotEquals(fp(a), fp(b));
        assertEquals(fp(a), fp(SecurityDocuments.incident(ctx(), incident("LOW", "OPEN", "one"), null, List.of(), List.of())));
    }

    private static String fp(String html) {
        int at = html.indexOf("Document fingerprint ") + "Document fingerprint ".length();
        return html.substring(at, at + 19);
    }

    @Test void incidentTimesAreCompanyTimeAndSeriousIncidentsGetARedBand() {
        String html = SecurityDocuments.incident(ctx(), incident("CRITICAL", "OPEN", "x"), null, List.of(), List.of());
        assertTrue(html.contains("11 Dec 2026, 02:30"), "00:30 UTC is 02:30 in Johannesburg");
        assertFalse(html.contains("00:30"));
        assertTrue(html.contains("class=\"cls cls-red\">CONFIDENTIAL"));
        assertTrue(html.contains("Not yet"), "unacknowledged incidents say so");
        assertTrue(html.contains("Open for"));
        String low = SecurityDocuments.incident(ctx(), incident("LOW", "RESOLVED", "x"), null, List.of(), List.of());
        assertTrue(low.contains("class=\"cls cls-ink\">CONFIDENTIAL"));
        assertTrue(low.contains("Reporting officer") && low.contains("Client representative"));
    }

    @Test void aLostFirearmIsWatermarkedAndShortAmmunitionIsFlagged() {
        String html = SecurityDocuments.firearm(ctx(), firearm("LOST"), List.of(custody("2 rounds fired"), custody(null)));
        assertTrue(html.contains("class=\"watermark\">LOST"));
        assertTrue(html.contains("SAPS report overdue"));
        assertTrue(html.contains("No SAPS case number has been recorded yet."));
        assertEquals(1, count(html, "class=\"row-bad\""), "only the return with rounds missing is red");
        assertTrue(html.contains("Short: 2 rounds fired"));
        assertTrue(html.contains("PSiRA 3104552"));
        assertTrue(html.contains("Armourer") && html.contains("Responsible person"));
        String issued = SecurityDocuments.firearm(ctx(), firearm("ISSUED"), List.of());
        assertFalse(issued.contains("class=\"watermark\""));
    }

    @Test void thePayStatementSaysItIsNotAPayslipAndIsDraftUntilApproved() {
        List<PayLine> lines = List.of(
                new PayLine(LocalDate.of(2026, 11, 1), "SUNDAY", "Sunday", new BigDecimal("12"), 5940, 71280),
                new PayLine(LocalDate.of(2026, 11, 2), "REGULAR", "Ordinary", new BigDecimal("11"), 2970, 32670),
                new PayLine(LocalDate.of(2026, 11, 2), "OVERTIME", "Overtime", new BigDecimal("1.5"), 4455, 6683));
        PayGuard g = new PayGuard("Nomvula Zulu", "SG-1", "Grade C", "2987116");
        String draft = SecurityDocuments.payStatement(ctx(), g, new PayPeriod("Nov", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15), "DRAFT"), lines);
        assertTrue(draft.contains("class=\"watermark\">DRAFT"));
        assertTrue(draft.contains("This is not a payslip"));
        assertTrue(draft.contains("R 1,106.33"), "gross is the sum of the lines");
        assertTrue(draft.contains("24.5"), "total hours");
        assertTrue(draft.indexOf(">Ordinary<") < draft.indexOf(">Overtime<") && draft.indexOf(">Overtime<") < draft.indexOf(">Sunday<"),
                "summary in a fixed order: ordinary, overtime, Sunday");
        String paid = SecurityDocuments.payStatement(ctx(), g, new PayPeriod("Nov", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15), "PAID"), lines);
        assertFalse(paid.contains("class=\"watermark\""));
        assertFalse(draft.contains("PAYE</td>") || draft.contains("UIF</td>"), "no deduction lines are invented");
    }

    @Test void theReportsFlagShortfallsAndSaySoWhenThereAreNoIncidents() {
        String cov = SecurityDocuments.siteCoverage(ctx(), new SiteCoverageReport(UUID.randomUUID(), "Westgate", "2026-11", 100, 90, 6, 2, 2, 1000, 90, 100, 95, 5, 500, 0, Map.of()));
        assertTrue(cov.contains("November 2026"));
        assertTrue(cov.contains("Missed shifts"));
        assertTrue(cov.contains("No incidents were reported at this site in November 2026."));
        MonthlySummaryReport m = new MonthlySummaryReport(UUID.randomUUID(), "2026-11", 20, 17, 3, 0, 200, 85, 0, Map.of(), 4, List.of(
                new MonthlySummaryReport.SiteSummary(UUID.randomUUID(), "Good site", 10, 10, 0, 0, 100, 100, 0),
                new MonthlySummaryReport.SiteSummary(UUID.randomUUID(), "Bad site", 10, 7, 3, 0, 100, 70, 0)));
        String sum = SecurityDocuments.monthlySummary(ctx(), m);
        assertTrue(sum.indexOf("Bad site") < sum.indexOf("Good site"), "lowest coverage first");
        assertEquals(1, count(sum, "class=\"row-bad\""));
    }

    @Test void theVettingRecordIsRestrictedAndFlagsHitsAndOverdueReviews() {
        String html = SecurityDocuments.cpVetting(ctx(), new Principal("Full Name", "KESTREL", "HIGH", "VETTED", true), List.of(
                new Vetting("PEP_CHECK", "HIT", "Desk", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 1), "R1"),
                new Vetting("ADVERSE_MEDIA", "CLEAR", "Desk", LocalDate.of(2026, 10, 1), LocalDate.of(2027, 4, 1), "R2")), null);
        assertTrue(html.contains("RESTRICTED"));
        assertTrue(html.contains("PEP check (politically exposed person)"));
        assertTrue(html.contains("Reviews overdue"));
        assertTrue(html.contains("Left out on purpose"));
        assertFalse(html.contains("Engagement declined"));
    }

    @Test void theAccessRegisterIsLandscapeAndCarriesAPersonalInformationNote() {
        String html = everyDocument().get(9);
        assertTrue(html.contains("size: A4 landscape"));
        assertTrue(html.contains("Personal information"));
        assertTrue(html.contains("ID numbers are never printed"));
        assertTrue(html.contains("2 Nov 07:00"), "05:00 UTC is 07:00 company time");
        assertTrue(html.contains("Still on site"));
    }

    @Test void labelsAreNumberedAndCarryTheCompany() {
        String html = SecurityDocuments.checkpointSheet(ctx(), "Westgate", List.of(
                new QrLabel(1, "Gate", null, "Westgate", "data:image/png;base64,AA==", false),
                new QrLabel(2, "Bay", "Pillar", "Westgate", "data:image/png;base64,AA==", true),
                new QrLabel(3, "Fence", null, "Westgate", "data:image/png;base64,AA==", false)));
        assertTrue(html.contains(">01<") && html.contains(">02<") && html.contains(">03<"));
        assertEquals(3, count(html, "class=\"label\""));
        assertEquals(1, count(html, "NFC tag fitted"));
        assertTrue(html.contains("Placing the labels"));
        assertTrue(SecurityDocuments.checkpointSheet(ctx(), "Empty", List.of()).contains("Nothing to print"));
    }

    @Test void formatsReadTheSouthAfricanWay() {
        assertEquals("R 1,234.56", SecDocFormat.rand(123456));
        assertEquals("-R 12.00", SecDocFormat.rand(-1200));
        assertEquals("10,430.5", SecDocFormat.hours(new BigDecimal("10430.50")));
        assertEquals("12", SecDocFormat.hours(new BigDecimal("12.00")));
        assertEquals("96.4%", SecDocFormat.pct(96.43));
        assertEquals("100%", SecDocFormat.pct(100));
        assertEquals("0%", SecDocFormat.pct(Double.NaN));
        assertEquals("45 min", SecDocFormat.between(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T00:45:00Z")));
        assertEquals("2 h 05 min", SecDocFormat.between(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-01T02:05:00Z")));
        assertEquals("3 d 4 h", SecDocFormat.between(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-04T04:00:00Z")));
        assertEquals("", SecDocFormat.between(Instant.parse("2026-01-02T00:00:00Z"), Instant.parse("2026-01-01T00:00:00Z")));
        assertEquals("13 Dec 2026, 17:42 SAST", SecDocFormat.issued(Instant.parse("2026-12-13T15:42:00Z"), JHB));
        assertEquals("November 2026", SecurityDocuments.monthName("2026-11"));
        assertEquals("Q4", SecurityDocuments.monthName("Q4"));
    }

    @Test void theKitHelpersAreSafe() {
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", SecDocKit.esc("<b>&\"'"));
        assertEquals("ab", SecDocKit.esc("a\u0007b"), "control characters would break the XML parser");
        assertEquals("In progress", SecDocKit.human("IN_PROGRESS"));
        assertTrue(SecDocKit.bar(150, "ok").contains("width:100.0%"));
        assertTrue(SecDocKit.bar(-5, "ok").contains("width:0.0%"));
    }

    @Test void securityPrintsNoPdfWithIText() throws Exception {
        Path root = Path.of("src/main/java/za/co/handyflow/platform/security");
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : (Iterable<Path>) files.filter(p -> p.toString().endsWith(".java"))::iterator) {
                String s = Files.readString(f);
                assertFalse(s.contains("com.itextpdf"), f + " still uses iText");
                assertFalse(s.contains("new URL(") || s.contains("new java.net.URL("), f + " fetches a URL; logos come only as data URIs");
            }
        }
        for (String svc : List.of("IncidentPdfService", "ArmouryPdfService", "SecurityGuardPayStatementPdfService", "PdfReportService",
                "SiteAccessPdfService", "CheckpointQrPdfService", "CpCompliancePdfService")) {
            String s = Files.readString(root.resolve("application/internal/" + svc + ".java"));
            assertTrue(s.contains("printer.print(SecurityDocuments."), svc + " prints through the shared renderer");
        }
        assertTrue(Files.readString(Path.of("src/main/resources/documents/security-document.html")).contains("th:utext=\"${html}\""));
    }

    @Test void thePayStatementStillWorksForAGuardWhoHasLeft() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/application/internal/SecurityGuardPayStatementPdfService.java"));
        assertTrue(s.contains("guardRepository.findAnyById(tenantId, guardId)"), "final pay statements for guards who left");
        String a = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/security/application/internal/ArmouryPdfService.java"));
        assertTrue(a.contains("guardRepository.findAnyById(tenantId, k)"), "old register entries still name the guard");
    }

    private static int count(String s, String what) {
        int n = 0, i = 0;
        while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); }
        return n;
    }
}
