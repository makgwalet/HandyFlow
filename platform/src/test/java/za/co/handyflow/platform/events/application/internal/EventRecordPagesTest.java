package za.co.handyflow.platform.events.application.internal;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.events.domain.model.*;
import za.co.handyflow.platform.events.dto.*;
import za.co.handyflow.platform.shared.document.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class EventRecordPagesTest {

    private static final HtmlPdfDocumentRenderer PRINTER = new HtmlPdfDocumentRenderer();
    static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");
    static final String CODE = "HF-EVT-3f0c9a5e-0000-4000-8000-000000000123";
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    static Event event() {
        return PrintedLook.entity(Event.class, "eventNumber", "EVT-0001", "title", "Sample Heritage Day Gala – Évening", "startDatetime", LocalDateTime.of(2027, 2, 20, 18, 30), "venueName", "Sample Hall, Testville");
    }
    static EventGuest guest(String name) {
        return PrintedLook.entity(EventGuest.class, "fullName", name, "ticketNumber", "TKT-000123", "qrCode", CODE, "company", "Sample Trading (Pty) Ltd");
    }
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    static RegistrationDashboardResponse registrations(int n) {
        List<RegistrationDashboardResponse.TierRow> t = new ArrayList<>();
        for (int i = 0; i < Math.min(n, 4); i++) t.add(new RegistrationDashboardResponse.TierRow(ID, new String[]{"VIP", "Standard", "Student", "Table of 10"}[i], d("950"), 100, 80, 20, 71, d("76000")));
        return new RegistrationDashboardResponse(ID, "EVT-0001", "x", "IN_PROGRESS", 320, 400, d("80"), 80L, 0, 9, 4, 284, Map.of(), Map.of(), t, List.of(), d("251500"), 0);
    }
    static CloseOutResponse closeOut(int n) {
        List<BudgetSummaryResponse.LineSummary> lines = new ArrayList<>();
        List<SupplierSummary> suppliers = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            lines.add(new BudgetSummaryResponse.LineSummary(ID, "CATERING", "Budget line " + (i + 1), d("50000"), d("48000"), d("48000"), d("30000"), d("52000"), d("-2000"), i % 2 == 1));
            suppliers.add(new SupplierSummary(ID, "Sample supplier " + (i + 1) + " CC", 2, d("48000"), d("48000"), d("30000"), i % 2 == 0 ? d("18000") : d("0")));
        }
        List<CloseOutResponse.CloseOutCheck> checks = List.of(new CloseOutResponse.CloseOutCheck("A", "Every guest is accounted for", true, "Nothing open"),
                new CloseOutResponse.CloseOutCheck("B", "All suppliers are paid", false, "R18,000.00 is still to be paid to 2 suppliers"));
        var budget = new BudgetSummaryResponse("APPROVED", d("200000"), d("192000"), d("192000"), d("120000"), d("208000"), d("-8000"), d("72000"), d("650"), null, lines, List.of());
        return new CloseOutResponse(ID, "EVT-0001", "x", "IN_PROGRESS", new CloseOutResponse.AttendanceSummary(320, 284, 36, 12, 9, 4, d("88.8")), budget, suppliers, checks, false, NOW);
    }

    private static byte[] print(RecordDocument r) { return PRINTER.pdf(RecordDocument.TEMPLATE, r.model()); }

    @Test void theTicket() {
        byte[] pdf = print(EventRecordPages.ticket(event(), guest("Zoë Ñkosi-Müller"), "VIP"));
        assertEquals(1, PrintedLook.pages(pdf));
        PrintedLook.sameWordsAsBefore("event-ticket", pdf);
        PrintedLook.looksAsApproved("event-ticket", pdf);
    }

    @Test void theCodeOnThePrintedTicketScansAsTheGuestsEntryCode() throws Exception {
        try (var doc = Loader.loadPDF(print(EventRecordPages.ticket(event(), guest("Sample"), null)))) {
            var page = new PDFRenderer(doc).renderImageWithDPI(0, 150);
            assertEquals(CODE, new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(page)))).getText());
        }
    }

    @Test void aVeryLongNameStillFitsOneTicket() {
        assertEquals(1, PrintedLook.pages(print(EventRecordPages.ticket(event(), guest("Ṱhilivhali-" + "Averylongsurname".repeat(6)), "VIP"))));
    }

    @Test void theCloseOutPack() {
        byte[] pdf = print(EventRecordPages.closeOut(event(), registrations(3), closeOut(3), NOW));
        PrintedLook.sameWordsAsBefore("event-close-out", pdf);
        PrintedLook.looksAsApproved("event-close-out", pdf);
    }

    @Test void aLongPackKeepsEveryLine() {
        byte[] pdf = print(EventRecordPages.closeOut(event(), registrations(4), closeOut(400), NOW));
        String text = PrintedLook.text(pdf);
        assertTrue(PrintedLook.pages(pdf) >= 25, PrintedLook.pages(pdf) + " pages");
        assertEquals(400, text.split("Budget line ", -1).length - 1);
        assertEquals(400, text.split("Sample supplier ", -1).length - 1);
        assertTrue(text.split("Variance", -1).length - 1 > 5, "the heading repeats");
    }
}
