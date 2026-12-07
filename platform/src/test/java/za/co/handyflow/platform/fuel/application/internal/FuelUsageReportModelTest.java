package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelDispatch;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FuelUsageReportModelTest {
    private static final Instant FROM = Instant.parse("2026-11-30T22:00:00Z"), TO = Instant.parse("2026-12-06T21:59:59Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private static FuelDispatch d(UUID vehicle, String name, String litres, BigDecimal price, BigDecimal cost, Instant at) {
        FuelDispatch x = FuelDispatch.create(null, UUID.randomUUID(), vehicle, null, null, name, new BigDecimal(litres), price, at, null, null, null, null,
                new BigDecimal("1000"), new BigDecimal("900"));
        if (cost != null) x.recordCostSnapshot(cost);
        return x;
    }

    @Test @DisplayName("groups by vehicle id, sorts by litres, costs at tank cost, totals add up")
    void rollup() {
        UUID v = UUID.randomUUID();
        var m = FuelUsageReportModel.of(List.of(
                d(v, "Truck 1", "100", new BigDecimal("25"), new BigDecimal("20"), Instant.parse("2026-12-01T08:00:00Z")),
                d(v, "truck one", "50", new BigDecimal("25"), new BigDecimal("20"), Instant.parse("2026-12-03T08:00:00Z")),
                d(null, "Bakkie", "400", new BigDecimal("25"), null, Instant.parse("2026-12-02T08:00:00Z"))), FROM, TO, "Karoo Fuels", TODAY);
        assertEquals(2, m.rows().size());
        assertEquals("Bakkie", m.rows().get(0).label());
        assertEquals("truck one", m.rows().get(1).label(), "label is the newest typed name");
        assertEquals("2", m.rows().get(1).count());
        assertEquals("3", m.totalDispatches());
        assertEquals("2", m.recipientCount());
        assertEquals("550.0 L", m.totalLitres());
        assertEquals("550.0 L", m.grandLitres());
        assertFalse(m.partialCost());
        assertTrue(m.totalCost().replace('\u00a0', ' ').contains("13 000.00"), m.totalCost()); // 150*20 + 400*25
    }

    @Test @DisplayName("a dispatch with neither cost nor price marks its row and the total as partial")
    void partial() {
        var m = FuelUsageReportModel.of(List.of(d(null, "Loose", "10", null, null, Instant.parse("2026-12-01T08:00:00Z"))), FROM, TO, "K", TODAY);
        assertTrue(m.partialCost());
        assertTrue(m.rows().get(0).unpriced());
        assertTrue(m.rows().get(0).cost().endsWith("*"));
        assertTrue(m.totalCost().endsWith("*"));
    }

    @Test @DisplayName("empty period and blank company still produce a model")
    void empty() {
        var m = FuelUsageReportModel.of(List.of(), FROM, TO, " ", TODAY);
        assertFalse(m.hasRows());
        assertEquals("Company", m.company());
        assertEquals("0.0 L", m.totalLitres());
        assertTrue(m.period().contains("1 Dec 2026") && m.period().contains("6 Dec 2026"), m.period());
    }

    /** Runs the real engine (Thymeleaf + OpenHTMLtoPDF); needs the Maven build. */
    @Test @DisplayName("the real template renders, escapes tenant text, and prints a PDF")
    void rendersWithTheRealEngine() {
        var m = FuelUsageReportModel.of(List.of(d(null, "<script>alert(1)</script>", "10", new BigDecimal("25"), null, Instant.parse("2026-12-01T08:00:00Z"))), FROM, TO, "Karoo", TODAY);
        Map<String, Object> model = Map.of("doc", m, "brand", DocumentBranding.of("Karoo", "TEAL", null, null, true));
        var r = new HtmlPdfDocumentRenderer();
        String html = r.html("fuel-usage-report", model);
        assertFalse(html.contains("<script>alert"));
        assertTrue(html.contains("&lt;script&gt;"));
        byte[] pdf = r.pdf("fuel-usage-report", model);
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
        byte[] empty = r.pdf("fuel-usage-report", Map.of("doc", FuelUsageReportModel.of(List.of(), FROM, TO, "Karoo", TODAY), "brand", DocumentBranding.of("Karoo", null, null, null, true)));
        assertTrue(empty.length > 500);
    }
}
