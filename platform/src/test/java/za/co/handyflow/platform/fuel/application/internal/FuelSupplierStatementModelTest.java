package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fuel.domain.model.FuelReceipt;
import za.co.handyflow.platform.fuel.domain.model.FuelSupplier;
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

class FuelSupplierStatementModelTest {
    private static final TenantId T = TenantId.of(UUID.randomUUID());
    private static final Instant FROM = Instant.parse("2026-11-30T22:00:00Z"), TO = Instant.parse("2026-12-06T21:59:59Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private static FuelReceipt receipt(UUID tank, String litres, String price, String dn, String inv) {
        return FuelReceipt.create(T, tank, UUID.randomUUID(), new BigDecimal(litres), new BigDecimal(price), Instant.parse("2026-12-02T08:00:00Z"), dn, inv, BigDecimal.ZERO, new BigDecimal(litres));
    }

    private static String n(String s) { return s.replace(' ', ' '); }

    @Test @DisplayName("rows, tank names, references and totals")
    void rows() {
        UUID tank = UUID.randomUUID();
        FuelSupplier s = FuelSupplier.create(T, "Acme Fuels", "Thabo", "0821234567", null, "ACC-9");
        var m = FuelSupplierStatementModel.of(s, List.of(receipt(tank, "1000", "20", "DN1", "INV1"), receipt(UUID.randomUUID(), "500", "21.5", null, null)),
                Map.of(tank, "Diesel 1"), FROM, TO, "Karoo Fuels", TODAY);
        assertEquals(2, m.rows().size());
        assertEquals("Diesel 1", m.rows().get(0).tank());
        assertEquals("DN1 / INV1", m.rows().get(0).reference());
        assertEquals("—", m.rows().get(1).tank(), "a tank we cannot name prints a dash");
        assertEquals("—", m.rows().get(1).reference());
        assertEquals("2", m.receiptCount());
        assertEquals("1 500.0 L", n(m.totalLitres()));
        assertTrue(n(m.totalCost()).contains("30 750.00"), m.totalCost()); // 20000 + 10750
        assertEquals("Thabo · 0821234567", m.supplierContact());
        assertTrue(m.hasAccount());
    }

    @Test @DisplayName("no receipts, no contact, no account")
    void empty() {
        FuelSupplier s = FuelSupplier.create(T, "Acme", null, null, null, " ");
        var m = FuelSupplierStatementModel.of(s, List.of(), Map.of(), FROM, TO, null, TODAY);
        assertFalse(m.hasRows());
        assertFalse(m.hasContact());
        assertFalse(m.hasAccount());
        assertEquals("Company", m.company());
    }

    /** Runs the real engine (Thymeleaf + OpenHTMLtoPDF); needs the Maven build. */
    @Test @DisplayName("the real template renders, escapes supplier text, and prints a PDF")
    void rendersWithTheRealEngine() {
        FuelSupplier s = FuelSupplier.create(T, "<b>Acme</b>", null, null, null, null);
        var m = FuelSupplierStatementModel.of(s, List.of(receipt(UUID.randomUUID(), "100", "20", "DN", null)), Map.of(), FROM, TO, "Karoo", TODAY);
        Map<String, Object> model = Map.of("doc", m, "brand", DocumentBranding.of("Karoo", "OCEAN", null, null, true));
        var r = new HtmlPdfDocumentRenderer();
        assertTrue(r.html("fuel-supplier-statement", model).contains("&lt;b&gt;Acme&lt;/b&gt;"));
        byte[] pdf = r.pdf("fuel-supplier-statement", model);
        assertEquals("%PDF", new String(pdf, 0, 4, java.nio.charset.StandardCharsets.ISO_8859_1));
        assertTrue(r.pdf("fuel-supplier-statement", Map.of("doc", FuelSupplierStatementModel.of(s, List.of(), Map.of(), FROM, TO, "Karoo", TODAY), "brand", model.get("brand"))).length > 500);
    }
}
