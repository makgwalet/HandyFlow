package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SafetyReminderRulesTest {
    private static final LocalDate MON = LocalDate.of(2026, 12, 14);

    @Test void sendsOnMondaysOnly() {
        assertTrue(SafetyReminderRules.isSendDay(MON));
        assertFalse(SafetyReminderRules.isSendDay(MON.plusDays(1)));
        assertFalse(SafetyReminderRules.isSendDay(MON.minusDays(1)));
    }

    @Test void wordsTheLines() {
        assertEquals("Sipho: induction expired 2026-12-01", SafetyReminderRules.inductionLine("Sipho", LocalDate.of(2026, 12, 1), MON));
        assertEquals("Sipho: induction runs out 2026-12-18", SafetyReminderRules.inductionLine("Sipho", LocalDate.of(2026, 12, 18), MON));
        assertEquals("PTW-007 (Thandi): still issued, ended 2026-12-10", SafetyReminderRules.permitLine(7, "Thandi", LocalDate.of(2026, 12, 10)));
    }

    @Test void groupsPerProjectAndClips() {
        var g = SafetyReminderRules.group(List.of(new String[]{"t1", "A", "x"}, new String[]{"t1", "B", "y"}, new String[]{"t1", "A", "z"}));
        assertEquals(2, g.size());
        assertEquals(List.of("x", "z"), g.get("t1|A"));
        List<String> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) many.add("l" + i);
        List<String> c = SafetyReminderRules.clip(many);
        assertEquals(16, c.size());
        assertTrue(c.get(15).startsWith("and 5 more"));
        assertEquals(3, SafetyReminderRules.clip(many.subList(0, 3)).size());
    }

    @Test void emailIsBrandedAndEscaped() {
        String html = CustomerEmail.html(new Brand("Mokoena Construction", "#1B3A6B", null, "", null, ""),
                ProjectEmails.safetyReminder("Kya <b>Sand</b>", List.of("Sipho: induction expired 2026-12-01"), "https://app.example.com"));
        assertTrue(html.contains("Mokoena Construction"));
        assertTrue(html.contains("Safety reminder"));
        assertTrue(html.contains("Sipho: induction expired"));
        assertFalse(html.contains("<b>Sand</b>"));
    }
}
