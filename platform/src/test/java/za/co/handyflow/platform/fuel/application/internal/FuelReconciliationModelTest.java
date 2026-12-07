package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.DipReading;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FuelReconciliationModelTest {
    private static final TenantId T = TenantId.of(UUID.randomUUID());
    private static final Instant FROM = Instant.parse("2026-11-30T22:00:00Z"), TO = Instant.parse("2026-12-06T21:59:59Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);
    private final FuelTank tank = FuelTank.create(T, "Tank 1", "diesel", new BigDecimal("20000"), null, new BigDecimal("20"));

    private DipReading dip(String actual, String book, String by, String notes) {
        return DipReading.create(T, tank.getId(), Instant.parse("2026-12-02T06:30:00Z"), new BigDecimal(actual), book == null ? null : new BigDecimal(book), by, notes);
    }

    private static String n(String s) { return s.replace(' ', ' '); }

    @Test @DisplayName("counts shortages, adds up shrinkage and net variance, marks the short rows")
    void summary() {
        var m = FuelReconciliationModel.of(tank, List.of(dip("9900", "10000", "Sipho", null), dip("10100", "10000", null, "after delivery"), dip("8000", "8050", "Thabo", null)),
                FROM, TO, "Karoo", TODAY);
        assertEquals("3", m.readingCount());
        assertEquals("2", m.negativeCount());
        assertEquals("150.0 L", n(m.totalShrinkage()));
        assertEquals("-50.0 L", n(m.netVariance()));
        assertTrue(m.netNegative());
        assertTrue(m.rows().get(0).negative());
        assertFalse(m.rows().get(1).negative());
        assertEquals("+100.0 L", n(m.rows().get(1).variance()));
        assertEquals("—", m.rows().get(1).readBy());
        assertEquals("after delivery", m.rows().get(1).notes());
        assertTrue(m.notice().startsWith("2 readings"));
        assertEquals("Tank 1 (DIESEL)", m.tankLine());
    }

    @Test @DisplayName("a reading with no book level prints a dash and is never a shortage; no readings means no notice")
    void noBook() {
        var m = FuelReconciliationModel.of(tank, List.of(dip("5000", null, "A", null)), FROM, TO, null, TODAY);
        assertEquals("—", m.rows().get(0).system());
        assertEquals("—", m.rows().get(0).variance());
        assertFalse(m.anyNegative());
        assertNull(m.notice());
        assertFalse(FuelReconciliationModel.of(tank, List.of(), FROM, TO, "K", TODAY).hasRows());
    }

    @Test @DisplayName("readings inside the company's tolerance are not marked or counted as shrinkage, are said so in the notice, and still count in the net variance")
    void withinTolerance() {
        var small = dip("9990", "10000", null, null);   // 10 L short
        var big = dip("9900", "10000", null, null);     // 100 L short
        var m = FuelReconciliationModel.of(tank, List.of(small, big), FROM, TO, "Karoo", TODAY, d -> d.getVarianceLitres().abs().compareTo(new BigDecimal("50")) > 0);
        assertEquals("1", m.negativeCount());
        assertEquals("100.0 L", n(m.totalShrinkage()));
        assertEquals("-110.0 L", n(m.netVariance()));
        assertFalse(m.rows().get(0).negative());
        assertTrue(m.rows().get(1).negative());
        assertTrue(m.notice().contains("1 other reading was below the book but within the company's dip tolerance"));

        var only = FuelReconciliationModel.of(tank, List.of(small), FROM, TO, "Karoo", TODAY, d -> false);
        assertEquals("0", only.negativeCount());
        assertFalse(only.anyNegative());
        assertTrue(only.notice().startsWith("1 other reading was below the book"));
    }

    /** Runs the real engine (Thymeleaf + OpenHTMLtoPDF); needs the Maven build. */
    @Test @DisplayName("the real template renders, escapes notes, and prints a PDF")
    void rendersWithTheRealEngine() {
        var m = FuelReconciliationModel.of(tank, List.of(dip("9900", "10000", "Sipho", "<i>leak?</i>")), FROM, TO, "Karoo", TODAY);
        Map<String, Object> model = Map.of("doc", m, "brand", DocumentBranding.of("Karoo", "EMERALD", null, null, true));
        var r = new HtmlPdfDocumentRenderer();
        assertTrue(r.html("fuel-reconciliation", model).contains("&lt;i&gt;leak?&lt;/i&gt;"));
        byte[] pdf = r.pdf("fuel-reconciliation", model);
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
        assertTrue(r.pdf("fuel-reconciliation", Map.of("doc", FuelReconciliationModel.of(tank, List.of(), FROM, TO, "Karoo", TODAY), "brand", model.get("brand"))).length > 500);
    }
}
