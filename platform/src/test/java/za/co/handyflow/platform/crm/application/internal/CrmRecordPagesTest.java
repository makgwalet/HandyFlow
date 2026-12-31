package za.co.handyflow.platform.crm.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.*;
import za.co.handyflow.platform.shared.document.*;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** The customer profile and the POPIA export on the real print engine. The export answers a legal request: nothing in it may go missing. */
class CrmRecordPagesTest {

    private static final HtmlPdfDocumentRenderer PRINTER = new HtmlPdfDocumentRenderer();
    static final Instant NOW = Instant.parse("2026-12-31T10:00:00Z");

    static Customer customer(String name) {
        return PrintedLook.entity(Customer.class, "name", name, "email", "sample@example.test", "phone", "000 000 0000", "notes", "Prefers a call after 14:00.\nSecond line of the note.",
                "customerType", CustomerType.values()[0], "status", CustomerStatus.values()[0],
                "address", new HashMap<>(Map.of("street", "1 Sample Street", "suburb", "Testville", "city", "Mthatha", "province", "Eastern Cape", "postalCode", "0000")),
                "tags", new LinkedHashSet<>(List.of("sample", "wholesale")), "createdAt", Instant.parse("2025-03-02T08:00:00Z"), "updatedAt", Instant.parse("2026-12-01T08:00:00Z"));
    }

    static List<CustomerActivity> activities(int n) {
        List<CustomerActivity> out = new ArrayList<>();
        ActivityType[] types = ActivityType.values();
        for (int i = 0; i < n; i++) out.add(PrintedLook.entity(CustomerActivity.class, "activityType", types[i % types.length], "createdAt", Instant.parse("2025-03-02T08:00:00Z").plusSeconds(i * 28800L),
                "note", i % 2 == 0 ? "Invented note " + (i + 1) + "." : null, "payload", i % 2 == 1 ? new TreeMap<String, Object>(Map.of("field", "phone", "new", "000 000 0000")) : null));
        return out;
    }

    private static byte[] print(RecordDocument d) { return PRINTER.pdf(RecordDocument.TEMPLATE, d.model()); }

    @Test void theProfile() {
        byte[] pdf = print(CrmRecordPages.profile(customer("Zoë Ñkosi-Müller"), activities(1), NOW));
        PrintedLook.sameWordsAsBefore("crm-customer-profile", pdf);
        PrintedLook.looksAsApproved("crm-customer-profile", pdf);
    }

    @Test void theExport() {
        byte[] pdf = print(CrmRecordPages.popiaExport(customer("Zoë Ñkosi-Müller"), activities(1), "Sample Officer", NOW));
        PrintedLook.sameWordsAsBefore("crm-popia-export", pdf);
        PrintedLook.looksAsApproved("crm-popia-export", pdf);
    }

    @Test void aLongExportHoldsTheCompleteHistoryAndItsClosingStatement() {
        byte[] pdf = print(CrmRecordPages.popiaExport(customer("Ṱhilivhali Ṋemaḓzivhanani"), activities(1000), "Sample Officer", NOW));
        String text = PrintedLook.text(pdf);
        assertTrue(PrintedLook.pages(pdf) >= 30, PrintedLook.pages(pdf) + " pages");
        assertEquals(500, text.split("Invented note", -1).length - 1);
        assertEquals(500, text.split("field: phone", -1).length - 1);
        assertTrue(text.contains("Ṱhilivhali Ṋemaḓzivhanani"));
        assertTrue(text.contains("POPIA Section 23") && text.contains("complete processing history"));
    }

    @Test void whatIsMissingIsShownAsADashAndNeverLeftOut() {
        Customer c = customer("Sample");
        List<String> labels = CrmRecordPages.popiaExport(c, List.of(), "x", NOW).blocks().stream().filter(RecordDocument.Pairs.class::isInstance).map(RecordDocument.Pairs.class::cast)
                .flatMap(p -> p.rows().stream()).filter(r -> r.value().equals("—")).map(DocumentParts.Row::label).toList();
        assertEquals(List.of("VAT Number"), labels);
    }

    @Test void anythingTypedByAPersonIsPrintedAsText() {
        String text = PrintedLook.text(print(CrmRecordPages.profile(customer("<b>A</b> & <script>B</script>"), List.of(), NOW)));
        assertTrue(text.contains("<b>A</b> & <script>B</script>"), text);
    }
}
