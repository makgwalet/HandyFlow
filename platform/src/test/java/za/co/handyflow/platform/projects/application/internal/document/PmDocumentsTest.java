package za.co.handyflow.platform.projects.application.internal.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.document.PmDocModels.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Projects document rules and pages: pure Java, no Spring or PDF engine needed. */
class PmDocumentsTest {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 12, 11, 15, 44, 0, 0, SAST);
    private static final DocumentBranding BRAND = DocumentBranding.of("Acme <Build> & Co", "TEAL", null, null, true);
    private static final Company CO = new Company("Acme <Build> & Co", List.of("1 Main Rd"), "VAT 4123456789", "Acme · VAT 4123456789");
    private static final ProjectInfo P = new ProjectInfo("PRJ0001", "Depot <script>", "Client", "Site", "JBCC 1", "Ann PM",
            "ACTIVE", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31), new BigDecimal("1000000"));

    private static Risk risk(String no, int l, int i, String status, LocalDate review) {
        return new Risk(no, "Risk " + no, null, "SAFETY", l, i, "AMBER", status, "Control", "Owner", review, false,
                Instant.parse("2026-12-01T08:00:00Z"));
    }

    private static Snag snag(String no, String location, String severity, String status, LocalDate due) {
        return new Snag(no, "Snag " + no, null, location, severity, status, "Team", due, 0, null, Instant.parse("2026-12-01T08:00:00Z"));
    }

    // ── kit ──────────────────────────────────────────────────────────────────

    @Test
    void escapesEverythingThatReachesThePage() {
        assertEquals("&lt;b&gt;A&amp;B&quot;&#39;", PmDocKit.esc("<b>A&B\"'"));
        assertEquals("ab", PmDocKit.esc("a\u0001b"));
        String html = PmDocuments.riskRegister(BRAND, CO, P, List.of(), NOW);
        assertFalse(html.contains("<script>"));
        assertTrue(html.contains("Depot &lt;script&gt;"));
        assertTrue(html.contains("Acme &lt;Build&gt; &amp; Co"));
    }

    @Test
    void fingerprintIsStableAndSensitive() {
        assertEquals(PmDocKit.fingerprint("a", 1), PmDocKit.fingerprint("a", 1));
        assertNotEquals(PmDocKit.fingerprint("a", 1), PmDocKit.fingerprint("a", 2));
        assertTrue(PmDocKit.fingerprint("x").matches("[0-9A-F]{4}-[0-9A-F]{4}"));
    }

    @Test
    void noGlyphsTheEmbeddedFontCannotDraw() {
        String all = PmDocuments.riskRegister(BRAND, CO, P, List.of(risk("R-1", 5, 5, "OPEN", null)), NOW)
                + PmDocuments.snagList(BRAND, CO, P, List.of(snag("SN1", "A", "LOW", "OPEN", null)), NOW);
        assertFalse(all.contains("✓"), "tick mark is not in Liberation Sans");
        assertFalse(all.contains("✔"));
    }

    // ── risk register ────────────────────────────────────────────────────────

    @Test
    void ratingIsRecomputedFromTheScore() {
        assertEquals("RED", PmDocuments.ratingOf(risk("a", 3, 5, "OPEN", null)));
        assertEquals("AMBER", PmDocuments.ratingOf(risk("a", 3, 3, "OPEN", null)));
        assertEquals("GREEN", PmDocuments.ratingOf(risk("a", 2, 4, "OPEN", null)));
    }

    @Test
    void heatMapCountsOpenRisksByCell() {
        int[][] c = PmDocuments.heatCounts(List.of(risk("a", 4, 4, "OPEN", null), risk("b", 4, 4, "OPEN", null),
                risk("c", 9, 0, "OPEN", null)));
        assertEquals(2, c[4][4]);
        assertEquals(1, c[5][1], "out-of-range values are clamped into the grid");
    }

    @Test
    void registerListsOpenRisksHighestFirstAndFlagsOverdueReviews() {
        String html = PmDocuments.riskRegister(BRAND, CO, P, List.of(
                risk("R-1", 2, 2, "OPEN", LocalDate.of(2027, 1, 1)),
                risk("R-2", 5, 4, "OPEN", LocalDate.of(2026, 12, 1)),
                risk("R-3", 5, 5, "CLOSED", null)), NOW);
        assertTrue(html.indexOf(">R-2<") < html.indexOf(">R-1<"));
        assertTrue(html.contains("Closed, mitigated and accepted risks"));
        assertTrue(html.contains("size: A4 landscape"));
        assertTrue(html.contains("class=\"nowrap late\">1 Dec 2026"));
    }

    // ── site diary ───────────────────────────────────────────────────────────

    @Test
    void diaryMarksIncidentsAmendmentsAndLabour() {
        Instant created = Instant.parse("2026-12-10T15:00:00Z");
        Diary d = new Diary(LocalDate.of(2026, 12, 10), "SUNNY", null, 30, 40, "Work", null, null, "Fall from ladder",
                null, null, null, "Sam", created, created.plusSeconds(3600));
        String html = PmDocuments.siteDiary(BRAND, CO, P, d, NOW);
        assertTrue(html.contains("Incident reported"));
        assertTrue(html.contains("Amended"));
        assertTrue(html.contains("30 of 40 planned"));
        assertTrue(html.contains("No progress notes recorded."), "a blank section says so instead of disappearing");
        assertEquals(75, PmDocuments.labourPct(30, 40));
        assertFalse(PmDocuments.wasAmended(created, created.plusSeconds(600)));
    }

    // ── snag list ────────────────────────────────────────────────────────────

    @Test
    void snagsGroupByLocationWithSevereFirstAndBlankLast() {
        var g = PmDocuments.byLocation(List.of(snag("SN3", null, "LOW", "OPEN", null),
                snag("SN2", "Bay 1", "LOW", "OPEN", null), snag("SN1", "Bay 1", "CRITICAL", "OPEN", null)));
        assertEquals(List.of("Bay 1", "Location not recorded"), List.copyOf(g.keySet()));
        assertEquals("SN1", g.get("Bay 1").get(0).number());
    }

    @Test
    void rejectedSnagIsOutstandingAndReadsReopened() {
        assertTrue(PmDocuments.outstanding(snag("SN1", "A", "LOW", "REJECTED", null)));
        assertFalse(PmDocuments.outstanding(snag("SN1", "A", "LOW", "RESOLVED", null)));
        assertEquals("Reopened", PmDocuments.snagStatusLabel("REJECTED"));
    }

    // ── variation order ──────────────────────────────────────────────────────

    private static ChangeOrder co(String status, Instant approved, Instant clientOk, Instant disputed) {
        return new ChangeOrder("CO-001", 1, "Extra", null, null, status, new BigDecimal("-1250.50"), 3, null, null, null,
                List.of(), List.of(), "Raiser", Instant.parse("2026-12-01T08:00:00Z"), null, "Boss", approved,
                null, null, null, null, clientOk, disputed, disputed == null ? null : "Too dear", null, null, null);
    }

    @Test
    void changeOrderWatermarksAndClientState() {
        assertTrue(PmDocuments.changeOrder(BRAND, CO, P, co("DRAFT", null, null, null), NOW).contains("class=\"watermark\">DRAFT"));
        assertFalse(PmDocuments.changeOrder(BRAND, CO, P, co("APPROVED", Instant.now(), null, null), NOW).contains("class=\"watermark\""));
        assertNull(PmDocuments.clientChip(co("SUBMITTED", null, null, null)));
        assertEquals("Awaiting client", PmDocuments.clientChip(co("APPROVED", Instant.now(), null, null)).text());
        assertEquals("Client disputes", PmDocuments.clientChip(co("APPROVED", Instant.now(), null, Instant.now())).text());
    }

    @Test
    void moneyAndDaysAreSigned() {
        assertEquals("−R 1 250.50", PmDocuments.signedMoney(new BigDecimal("-1250.5")));
        assertEquals("+R 10.00", PmDocuments.signedMoney(BigDecimal.TEN));
        assertEquals("+12 days", PmDocuments.daysText(12));
        assertEquals("−1 day", PmDocuments.daysText(-1));
        assertEquals("None", PmDocuments.daysText(0));
        assertEquals("R 31.25 m", PmDocuments.compactMoney(new BigDecimal("31250000")).replace(' ', ' '));
        assertEquals("R 612 k", PmDocuments.compactMoney(new BigDecimal("612000")).replace(' ', ' '));
    }
}
