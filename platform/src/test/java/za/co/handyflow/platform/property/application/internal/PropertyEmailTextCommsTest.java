package za.co.handyflow.platform.property.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PropertyEmailTextCommsTest {
    @Test void reminder_escapes_and_changes_tone() {
        String friendly = PropertyEmailText.reminder("FRIENDLY", "Thandi <b>", "Sunrise", "011 000", "R2,150.00", 5, List.of("Rent Dec: R2,150.00"), "FNB 6280", "A1B2C3");
        assertTrue(friendly.contains("friendly") || friendly.contains("oversight"));
        assertFalse(friendly.contains("<b>"));
        assertTrue(friendly.contains("A1B2C3"));
        String fin = PropertyEmailText.reminder("FINAL", "T", "Sunrise", null, "R1.00", 30, List.of(), null, null);
        assertTrue(fin.contains("final reminder"));
        assertFalse(fin.contains("Pay by EFT"));
        assertTrue(PropertyEmailText.reminderSubject("FINAL", "Sunrise").startsWith("Final reminder"));
    }

    @Test void digest_skips_empty_sections() {
        String h = PropertyEmailText.digest("Sunrise", "21 Dec", List.of(new PropertyEmailText.DigestSection("Arrears", List.of("Thandi R100.00")),
                new PropertyEmailText.DigestSection("Empty", List.of())));
        assertTrue(h.contains("Arrears") && !h.contains("Empty"));
        assertTrue(PropertyEmailText.digest("S", "w", List.of()).contains("Nothing needs your attention"));
    }

    @Test void text_version_drops_tags() {
        String t = PropertyEmailText.toText("<p>Dear <strong>A &amp; B</strong>,</p><ul><li>one</li><li>two</li></ul>");
        assertTrue(t.contains("Dear A & B,"));
        assertFalse(t.contains("<"));
        assertTrue(t.contains("one") && t.contains("two"));
    }
}
