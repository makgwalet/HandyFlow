package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PortalLinkRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @Test void countsDaysToTheEndOfTheLink() {
        assertEquals(5, PortalLinkRules.daysLeft(TODAY.plusDays(5), TODAY));
        assertEquals(0, PortalLinkRules.daysLeft(TODAY, TODAY));
        assertEquals(-3, PortalLinkRules.daysLeft(TODAY.minusDays(3), TODAY));
    }

    @Test void wordsEachCase() {
        assertEquals("Kya Sand: the client link runs out 2026-12-19 (5 days left)", PortalLinkRules.line("Kya Sand", TODAY.plusDays(5), TODAY));
        assertEquals("Kya Sand: the client link runs out 2026-12-15 (1 day left)", PortalLinkRules.line("Kya Sand", TODAY.plusDays(1), TODAY));
        assertEquals("Kya Sand: the client link runs out today", PortalLinkRules.line("Kya Sand", TODAY, TODAY));
        assertEquals("Kya Sand: the client link ran out 2026-12-13 (1 day ago)", PortalLinkRules.line("Kya Sand", TODAY.minusDays(1), TODAY));
        assertEquals("Kya Sand: the client link ran out 2026-12-04 (10 days ago)", PortalLinkRules.line("Kya Sand", TODAY.minusDays(10), TODAY));
    }

    @Test void emailIsBrandedAndNamesWhatToDo() {
        String html = CustomerEmail.html(new Brand("Mokoena Construction", "#1B3A6B", null, "", null, ""),
                ProjectEmails.portalLinksRunningOut(List.of("Kya Sand: the client link runs out today"), "https://app.example.com"));
        assertTrue(html.contains("Mokoena Construction"));
        assertTrue(html.contains("Client portal links"));
        assertTrue(html.contains("Portal access"));
        assertTrue(html.contains("Kya Sand: the client link runs out today"));
    }
}
