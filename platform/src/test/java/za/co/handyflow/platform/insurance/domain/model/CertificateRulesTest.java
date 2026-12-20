package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class CertificateRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Test void state_follows_the_expiry_date() {
        assertEquals("EXPIRED", CertificateRules.state(TODAY.minusDays(1), TODAY));
        assertEquals("EXPIRING", CertificateRules.state(TODAY, TODAY));
        assertEquals("EXPIRING", CertificateRules.state(TODAY.plusDays(30), TODAY));
        assertEquals("VALID", CertificateRules.state(TODAY.plusDays(31), TODAY));
        assertEquals("VALID", CertificateRules.state(null, TODAY));
    }

    @Test void days_left_can_be_negative() {
        assertEquals(-3L, CertificateRules.daysLeft(TODAY.minusDays(3), TODAY));
        assertEquals(10L, CertificateRules.daysLeft(TODAY.plusDays(10), TODAY));
        assertNull(CertificateRules.daysLeft(null, TODAY));
    }

    @Test void problems_are_found_in_order() {
        LocalDate e = TODAY.plusDays(90);
        assertNotNull(CertificateRules.problem(" ", "COID", null, null, e));
        assertNotNull(CertificateRules.problem("A".repeat(201), "COID", null, null, e));
        assertNotNull(CertificateRules.problem("Acme", "BOGUS", null, null, e));
        assertNotNull(CertificateRules.problem("Acme", "COID", new BigDecimal("-1"), null, e));
        assertNotNull(CertificateRules.problem("Acme", "COID", null, null, null));
        assertNotNull(CertificateRules.problem("Acme", "COID", null, e, TODAY));
        assertNull(CertificateRules.problem("Acme", "COID", new BigDecimal("1000000"), TODAY, e));
        assertNull(CertificateRules.problem("Acme", "PUBLIC_LIABILITY", null, null, e));
    }

    @Test void link_is_both_parts_or_neither() {
        assertNull(CertificateRules.linkProblem(null, null));
        assertNull(CertificateRules.linkProblem("", " "));
        assertNull(CertificateRules.linkProblem("PROJECT", "Sandton fit-out"));
        assertNotNull(CertificateRules.linkProblem("PROJECT", null));
        assertNotNull(CertificateRules.linkProblem(null, "Sandton"));
        assertNotNull(CertificateRules.linkProblem("OTHER", "Sandton"));
        assertNotNull(CertificateRules.linkProblem("CONTRACT", "A".repeat(201)));
    }

    @Test void a_later_end_date_starts_reminders_again() {
        assertNull(CertificateRules.stageAfterSave(TODAY, TODAY.plusDays(365), 7));
        assertEquals(7, CertificateRules.stageAfterSave(TODAY, TODAY, 7));
        assertEquals(7, CertificateRules.stageAfterSave(TODAY, TODAY.minusDays(1), 7));
        assertNull(CertificateRules.stageAfterSave(TODAY, TODAY, null));
    }

    @Test void reminder_line_reads_plainly() {
        assertEquals("• Acme – public liability cover ends in 14 days (2027-01-03)", CertificateRules.reminderLine("Acme", "public liability", LocalDate.of(2027, 1, 3), TODAY));
        assertEquals("• Acme – motor cover ends tomorrow (2026-12-21)", CertificateRules.reminderLine("Acme", "motor", TODAY.plusDays(1), TODAY));
        assertEquals("• Acme – motor cover ends today (its last day) (2026-12-20)", CertificateRules.reminderLine("Acme", "motor", TODAY, TODAY));
    }
}
