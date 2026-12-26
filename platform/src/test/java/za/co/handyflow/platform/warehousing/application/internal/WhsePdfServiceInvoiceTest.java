package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.HandlingLine;
import za.co.handyflow.platform.warehousing.application.internal.documents.WhseDocModels.SummaryLine;
import za.co.handyflow.platform.warehousing.domain.model.WhseBillingInvoice;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** The lines WhsePdfService puts on an invoice. How the pages look is tested in the documents package. */
class WhsePdfServiceInvoiceTest {

    private static WhseBillingInvoice invoice(String storage, String topUp) {
        WhseBillingInvoice inv = WhseBillingInvoice.create(UUID.randomUUID(), UUID.randomUUID(), "WH-0001",
                LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1),
                new BigDecimal(storage), new BigDecimal("50.00"), new BigDecimal("150.00"));
        if (topUp != null) inv.recordMinimumTopUp(new BigDecimal(topUp));
        return inv;
    }

    private static void sameMoney(String expected, BigDecimal actual) { assertEquals(0, new BigDecimal(expected).compareTo(actual), () -> expected + " but was " + actual); }

    private static BigDecimal sum(List<SummaryLine> lines) { return lines.stream().map(SummaryLine::amount).reduce(BigDecimal.ZERO, BigDecimal::add); }

    @Test
    @DisplayName("with a top-up, storage is split into goods held and the minimum-charge top-up")
    void topUpIsItsOwnLine() {
        WhseBillingInvoice inv = invoice("900.00", "620.00");
        List<SummaryLine> lines = WhsePdfService.chargeLines(inv);
        assertEquals("Storage of goods held", lines.get(0).label());
        sameMoney("280.00", lines.get(0).amount());
        assertEquals("Storage minimum charge top-up", lines.get(1).label());
        sameMoney("620.00", lines.get(1).amount());
        sameMoney(inv.getSubtotal().toPlainString(), sum(lines));
    }

    @Test
    @DisplayName("pallet/bin fees are their own line and storage of goods is what is left")
    void positionFeesLine() {
        WhseBillingInvoice inv = invoice("900.00", "100.00");
        inv.recordLocationFees(new BigDecimal("300.00"));
        List<SummaryLine> lines = WhsePdfService.chargeLines(inv);
        sameMoney("500.00", lines.get(0).amount());
        assertEquals("Pallet and bin position fees", lines.get(1).label());
        sameMoney("300.00", lines.get(1).amount());
        assertTrue(lines.get(2).label().contains("top-up"));
        sameMoney(inv.getSubtotal().toPlainString(), sum(lines));
    }

    @Test
    @DisplayName("with no top-up there is a single storage line and no top-up row")
    void noTopUp() {
        List<SummaryLine> lines = WhsePdfService.chargeLines(invoice("900.00", null));
        assertEquals(List.of("Storage", "Handling"), lines.stream().map(SummaryLine::label).toList());
    }

    private static WhseActivityBillingService.ChargeRow charge(String type, String desc, String qty, String price, String amount) {
        return new WhseActivityBillingService.ChargeRow(UUID.randomUUID(), type, LocalDate.of(2026, 10, 5), null, null,
                new BigDecimal(qty), new BigDecimal(price), new BigDecimal(amount), desc, UUID.randomUUID());
    }

    @Test
    @DisplayName("the activity charges behind the handling fee are listed with their total")
    void listsActivityCharges() {
        List<HandlingLine> out = new ArrayList<>();
        String note = WhsePdfService.handlingLines(invoice("900.00", null),
                List.of(charge("UNIT_PICKED", null, "40", "0.75", "30.00"), charge("MANUAL", "Labelling pallets", "4", "5.00", "20.00")), out);
        assertEquals(List.of("Units picked", "Labelling pallets", "Total handling"), out.stream().map(HandlingLine::description).toList());
        assertEquals("50.00", out.get(2).amount());
        assertNull(note, "the list matches the 50.00 handling fee, so no note");
        assertNotNull(WhsePdfService.handlingLines(invoice("900.00", null), List.of(charge("MANUAL", "Other", "1", "20", "20.00")), new ArrayList<>()));
    }

    @Test
    void noChargesMeansNoLines() {
        List<HandlingLine> out = new ArrayList<>();
        assertNull(WhsePdfService.handlingLines(invoice("900.00", null), List.of(), out));
        assertNull(WhsePdfService.handlingLines(invoice("900.00", null), null, out));
        assertTrue(out.isEmpty());
    }

    @Test
    @DisplayName("a client name can not break the file name")
    void fileNames() {
        assertEquals("Stock statement AB Foods.pdf", WhsePdfService.fileName("Stock statement A\"B\r\n Foods"));
        assertEquals("Packing slip PO-1-2.pdf", WhsePdfService.fileName("Packing slip PO/1/2"));
        assertEquals("document.pdf", WhsePdfService.fileName("\"\""));
    }

    @Test
    @DisplayName("no Warehousing class uses the old PDF library")
    void openPdfIsGone() throws Exception {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/za/co/handyflow/platform/warehousing"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) assertFalse(Files.readString(p).contains("com.lowagie"), p.toString());
        }
    }
}
