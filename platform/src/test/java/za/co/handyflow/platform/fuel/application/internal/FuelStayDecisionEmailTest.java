package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class FuelStayDecisionEmailTest {
    private static final LocalDate A = LocalDate.of(2026, 12, 10), D = LocalDate.of(2026, 12, 12);

    @Test @DisplayName("approved: says confirmed, lists vehicle and dates, links to the absolute portal url")
    void approved() {
        Content c = FuelStayDecisionEmail.content(true, "Karoo Stop", "CA 123", A, D, "Bay 4", "https://app.example.com/fuel/portal");
        assertEquals("Your overnight stay is confirmed", c.heading());
        assertEquals(3, c.facts().size());
        assertEquals("2026-12-10", c.facts().get(1).value());
        assertEquals("https://app.example.com/fuel/portal", c.button().url());
        assertTrue(String.join(" ", c.paragraphs()).contains("Bay 4"));
        assertEquals("Overnight stay confirmed for CA 123", FuelStayDecisionEmail.subject(true, "CA 123"));
    }

    @Test @DisplayName("declined: says so, offers other dates, no note paragraph when the note is blank")
    void declined() {
        Content c = FuelStayDecisionEmail.content(false, "Karoo Stop", "CA 123", A, D, " ", "https://x/fuel/portal");
        assertTrue(c.heading().contains("declined"));
        assertEquals(1, c.paragraphs().size());
        assertTrue(c.paragraphs().get(0).contains("other dates"));
        assertTrue(FuelStayDecisionEmail.subject(false, null).contains("your vehicle"));
    }
}
