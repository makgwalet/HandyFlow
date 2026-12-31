package za.co.handyflow.platform.shared.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.RecordDocument.*;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RecordDocumentTest {

    private static final HtmlPdfDocumentRenderer PRINTER = new HtmlPdfDocumentRenderer();
    private static final DocumentBranding BRAND = DocumentBranding.of("Sample", "NAVY", null, null, false);

    private static RecordDocument with(Block... blocks) { return new RecordDocument("Sample", BRAND, Head.titled(null, "Sample", List.of()), List.of(blocks), "", true, null); }

    private static Table table(int rows) {
        List<List<Cell>> r = new ArrayList<>();
        for (int i = 1; i <= rows; i++) r.add(List.of(Cell.of("Row" + i), Cell.of("Invented description of the line with a few words"), Cell.strong("R " + i + ".00")));
        return new Table(List.of(new Column("No", 1, false), new Column("What", 4, false), new Column("Amount", 1, true)), r, null, "Nothing here.");
    }

    /** The time is generous: it catches a document that became ten times slower, not a slow machine. */
    @Test void aHundredPagesPrintCompleteInAReasonableTime() {
        PRINTER.pdf(RecordDocument.TEMPLATE, with(table(5)).model());
        long start = System.nanoTime();
        byte[] pdf = PRINTER.pdf(RecordDocument.TEMPLATE, with(table(4000)).model());
        long ms = (System.nanoTime() - start) / 1_000_000;
        int pages = PrintedLook.pages(pdf);
        System.out.println("A table of 4000 rows: " + pages + " pages, " + ms + " ms, " + pdf.length / 1024 + " KB");
        assertTrue(pages >= 100, pages + " pages");
        assertTrue(ms < 40_000, ms + " ms");
        String text = PrintedLook.text(pdf);
        assertTrue(text.contains("Row1 ") && text.contains("Row4000 "));
        assertEquals(pages, text.split("What", -1).length - 1, "the heading stands on every page");
    }

    @Test void anEmptyTableSaysSo() { assertTrue(PrintedLook.text(PRINTER.pdf(RecordDocument.TEMPLATE, with(table(0)).model())).contains("Nothing here.")); }

    @Test void everyKindOfBlockPrintsItsWords() {
        String text = PrintedLook.text(PRINTER.pdf(RecordDocument.TEMPLATE, with(new Section(1, "One"), new Section(2, "Two"), new Section(3, "Three"), Text.of("Plain text"), Text.note("A note"),
                Text.closing("Closing"), new Pairs(List.of(new DocumentParts.Row("Label", "Value")), true, true), new Facts(List.of(Fact.of("Left"), Fact.strong("Right"), Fact.labelled("L", "Alone"))),
                new Amount("DUE", "R 5.00"), new Totals(List.of(new DocumentParts.Row("Sum", "R 1.00"), new DocumentParts.Row("All", "R 2.00")), true), new Notice("Mind this", Tone.WARN),
                new Code(QrImage.dataUri("x"), "Scan me"), new Rule(), new Gap(4), new Signature("Yours,", "A Person", "Role", null)).model()));
        for (String w : List.of("One", "Two", "Three", "Plain text", "A note", "Closing", "Label", "Value", "Left", "Right", "Alone", "DUE", "R 5.00", "Sum", "R 2.00", "Mind this", "Scan me", "Yours,", "A Person", "Role"))
            assertTrue(text.contains(w), w + " in " + text);
    }

    @Test void theSettingNamesEachDocumentAndRefusesATypingMistake() {
        assertFalse(new ApprovedLook("").isNew(PrintedDocument.EVENT_TICKET));
        assertFalse(new ApprovedLook(null).isNew(PrintedDocument.EVENT_TICKET));
        ApprovedLook two = new ApprovedLook(" event-ticket , clinic-letter,");
        assertTrue(two.isNew(PrintedDocument.EVENT_TICKET) && two.isNew(PrintedDocument.CLINIC_LETTER));
        assertFalse(two.isNew(PrintedDocument.CLINIC_REFERRAL));
        for (PrintedDocument d : PrintedDocument.values()) assertTrue(new ApprovedLook("all").isNew(d));
        assertTrue(assertThrows(IllegalStateException.class, () -> new ApprovedLook("event-tickets")).getMessage().contains("event-ticket,"));
    }
}
