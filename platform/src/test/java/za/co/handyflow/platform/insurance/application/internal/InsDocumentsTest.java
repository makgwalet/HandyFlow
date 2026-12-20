package za.co.handyflow.platform.insurance.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurance.application.internal.InsDocuments.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InsDocumentsTest {
    private static final DocumentBranding BRAND = DocumentBranding.of("Acme <b>Ltd</b>", "NAVY", null, null, true);
    private static final Company CO = new Company("Acme <b>Ltd</b>", List.of("1 Main Rd"), "Acme · VAT 123");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static PolicyV policy(String status, String start, String end, String premium, String sum) {
        return new PolicyV("P-1", "Santam", "MOTOR", status, "Hilux", LocalDate.parse(start), LocalDate.parse(end), n(sum), n(premium), "MONTHLY", n("5000"), "Jo", "note <script>");
    }

    @Test void escapesEverything() {
        assertEquals("&lt;b&gt;&amp;&quot;&#39;", InsDocuments.esc("<b>&\"'"));
        assertEquals("", InsDocuments.esc(null));
    }
    @Test void scheduleEscapesTenantText() {
        String h = InsDocuments.schedule(BRAND, CO, policy("ACTIVE", "2026-01-01", "2026-12-31", "100", "500000"),
                List.of(new ItemV("Bakkie <i>", "CA1", n("500000"), null)), List.of(new ContactV("BROKER", "Bo", null, "b@x.co")), TODAY);
        assertTrue(h.contains("Acme &lt;b&gt;Ltd&lt;/b&gt;"));
        assertTrue(h.contains("Bakkie &lt;i&gt;"));
        assertFalse(h.contains("<script>"));
        assertTrue(h.contains("Policy schedule"));
        assertTrue(h.contains("Broker"));
    }
    @Test void proofOfCoverOnlyWhenInForce() {
        assertTrue(InsDocuments.proofOfCover(BRAND, CO, policy("ACTIVE", "2026-01-01", "2026-12-31", "100", "500000"), List.of(), TODAY).contains("To whom it may concern"));
        assertThrows(IllegalStateException.class, () -> InsDocuments.proofOfCover(BRAND, CO, policy("LAPSED", "2026-01-01", "2026-12-31", "100", "500000"), List.of(), TODAY));
        assertThrows(IllegalStateException.class, () -> InsDocuments.proofOfCover(BRAND, CO, policy("ACTIVE", "2026-01-01", "2026-12-19", "100", "500000"), List.of(), TODAY));
        assertThrows(IllegalStateException.class, () -> InsDocuments.proofOfCover(BRAND, CO, policy("ACTIVE", "2026-12-21", "2027-12-19", "100", "500000"), List.of(), TODAY));
    }
    @Test void changePercent() {
        assertEquals(0, n("10.0").compareTo(InsDocuments.changePct(n("100"), n("110"))));
        assertEquals(0, n("-5.0").compareTo(InsDocuments.changePct(n("200"), n("190"))));
        assertNull(InsDocuments.changePct(n("0"), n("5")));
        assertNull(InsDocuments.changePct(null, n("5")));
    }
    @Test void comparisonMarksWorseInRed() {
        String h = InsDocuments.renewalComparison(BRAND, CO, policy("RENEWED", "2025-01-01", "2025-12-31", "100", "500000"), policy("ACTIVE", "2026-01-01", "2026-12-31", "120", "450000"), n("1200"), n("1440"), TODAY);
        assertTrue(h.contains("+20.0%"));
        assertTrue(h.contains("-10.0%"));
        assertTrue(h.contains("chip bad"));
    }
    @Test void claimPackHasAllParts() {
        ClaimV c = new ClaimV("CLM-2026-0001", "SETTLED", "THEFT", LocalDate.of(2026, 12, 1), "Sandton", "Stolen\nfrom yard", "Jo", "P-1", "Santam", "REF9", n("5000"),
                LocalDate.of(2026, 12, 3), n("4800"), n("4000"), n("500"), n("3500"), LocalDate.of(2026, 12, 15), "Approved <ok>", true);
        String h = InsDocuments.claimPack(BRAND, CO, c, List.of("Laptop"), List.of(new DocV("POLICE_REPORT", "case.pdf")), List.of(new EventV("1 Dec", "Jo", "Opened")), TODAY);
        assertTrue(h.contains("CLM-2026-0001"));
        assertTrue(h.contains("outside the dates"));
        assertTrue(h.contains("Stolen<br/>from yard"));
        assertTrue(h.contains("Approved &lt;ok&gt;"));
        assertTrue(h.contains("Police report"));
        assertTrue(h.contains("Laptop"));
    }
    @Test void emptyClaimStillPrints() {
        ClaimV c = new ClaimV("CLM-1", "REPORTED", "OTHER", LocalDate.of(2026, 12, 1), null, "x", null, "P-1", "Santam", null, null, null, null, null, null, null, null, null, false);
        String h = InsDocuments.claimPack(BRAND, CO, c, List.of(), List.of(), List.of(), TODAY);
        assertTrue(h.contains("No documents attached yet."));
        assertFalse(h.contains("Insurer's decision"));
    }
}
