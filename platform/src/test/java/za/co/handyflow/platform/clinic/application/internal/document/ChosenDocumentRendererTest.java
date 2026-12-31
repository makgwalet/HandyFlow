package za.co.handyflow.platform.clinic.application.internal.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.document.ApprovedLook;

import static org.junit.jupiter.api.Assertions.*;

class ChosenDocumentRendererTest {

    private static DocumentRenderer with(String setting) { return new ChosenDocumentRenderer(new ITextDocumentRenderer(), new HtmlDocumentRenderer(null), new ApprovedLook(setting)); }

    @Test void onlyTheApprovedTypeChanges() {
        DocumentRenderer r = with("clinic-referral");
        assertEquals("openhtmltopdf-1.1.37/record-1", r.forType("REFERRAL").name());
        for (String t : new String[]{"SICK_NOTE", "PRESCRIPTION", "MEDICAL_REPORT", "CONSENT_FORM", "LETTER"}) assertEquals("itext-7.2.5", r.forType(t).name(), t);
    }

    @Test void withoutASettingEverythingIsAsBefore() {
        ClinicalSamples.KEYS.keySet().forEach(t -> assertEquals("itext-7.2.5", with("").forType(t).name(), t));
    }

    @Test void anUnknownTypeIsRefused() { assertThrows(IllegalArgumentException.class, () -> with("").forType("INVOICE")); }
}
