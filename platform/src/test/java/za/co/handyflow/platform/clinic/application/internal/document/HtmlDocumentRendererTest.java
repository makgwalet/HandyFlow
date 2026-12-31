package za.co.handyflow.platform.clinic.application.internal.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;
import za.co.handyflow.platform.shared.document.PrintedLook;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Clinical documents on the shared template and the real print engine. Their wording has legal weight: a practitioner approves any change of it. */
class HtmlDocumentRendererTest {

    private static final HtmlDocumentRenderer RENDERER = new HtmlDocumentRenderer(new HtmlPdfDocumentRenderer());
    private static final String NAME = "Zoë Ñkosi-Müller";

    @Test void everyDocumentSaysWhatItSaidAndLooksAsApproved() {
        ClinicalSamples.all(PrintedLook.logo(), NAME, 2).forEach((type, model) -> {
            byte[] pdf = RENDERER.render(model);
            assertEquals(1, PrintedLook.pages(pdf), type);
            PrintedLook.sameWordsAsBefore(ClinicalSamples.KEYS.get(type), pdf);
            PrintedLook.looksAsApproved(ClinicalSamples.KEYS.get(type), pdf);
        });
    }

    @Test void aMissingLogoChangesNoWord() {
        ClinicalSamples.all(null, NAME, 2).forEach((type, model) -> PrintedLook.sameWordsAsBefore(ClinicalSamples.KEYS.get(type), RENDERER.render(model)));
    }

    @Test void aPictureThatCannotBeReadDoesNotStopTheDocument() {
        ClinicalSamples.all("data:image/png;base64,AAAAAAAAAAAAAAAA", NAME, 2).forEach((type, model) -> PrintedLook.sameWordsAsBefore(ClinicalSamples.KEYS.get(type), RENDERER.render(model)));
    }

    /** The iText renderer refused a report, referral or prescription that ran past its second page. */
    @Test void aLongDocumentIsPrintedInFullWithItsFooterOnEveryPage() {
        var all = ClinicalSamples.all(null, NAME, 200);
        for (String type : List.of("MEDICAL_REPORT", "PRESCRIPTION", "REFERRAL", "LETTER")) {
            byte[] pdf = RENDERER.render(all.get(type));
            String text = PrintedLook.text(pdf);
            int pages = PrintedLook.pages(pdf);
            assertTrue(pages > 2, type + " " + pages);
            assertEquals(pages, text.split("Verify code ABCD-1234", -1).length - 1, type);
            assertTrue(text.contains("Page " + pages + " of " + pages), type);
        }
        assertTrue(PrintedLook.pages(RENDERER.render(ClinicalSamples.all(null, NAME, 300).get("MEDICAL_REPORT"))) >= 30);
        assertEquals(200, PrintedLook.text(RENDERER.render(all.get("PRESCRIPTION"))).split("Examplamine", -1).length - 1);
    }

    @Test void namesKeepTheirLetters() {
        ClinicalSamples.all(null, "Ṱhilivhali Ṋemaḓzivhanani-Ḽukhwareni", 1).forEach((type, model) ->
                assertTrue(PrintedLook.text(RENDERER.render(model)).contains("Ṱhilivhali Ṋemaḓzivhanani-Ḽukhwareni"), type));
    }

    @Test void theReferencePackPrints() {
        ReferenceDocuments.all().forEach((name, model) -> assertTrue(RENDERER.render(model).length > 1000, name));
    }

    @Test void anInvalidModelIsRefusedBeforePrinting() {
        assertThrows(IllegalArgumentException.class, () -> RENDERER.render(new DocumentModel("", null, List.of(), null, false)));
    }

    /** Stored with every issued document, in a column of 60 characters. */
    @Test void theNameIsStable() { assertEquals("openhtmltopdf-1.1.37/record-1", RENDERER.name()); }
}
