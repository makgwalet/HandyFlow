package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PrivacyRulesTest {

    @Test void onlyFinishedAppointmentsCanBeRemoved() {
        for (String s : new String[]{"COMPLETED", "CANCELLED", "NO_SHOW"}) assertTrue(PrivacyRules.isFinal(s));
        for (String s : new String[]{"PENDING", "CONFIRMED", "IN_PROGRESS", null}) assertFalse(PrivacyRules.isFinal(s));
    }
    @Test void retentionIsEmptyOrSixToOneTwentyMonths() {
        assertTrue(PrivacyRules.validRetention(null));
        assertTrue(PrivacyRules.validRetention(6));
        assertTrue(PrivacyRules.validRetention(120));
        assertFalse(PrivacyRules.validRetention(5));
        assertFalse(PrivacyRules.validRetention(121));
        assertFalse(PrivacyRules.validRetention(0));
    }
    @Test void cutoffIsMonthsBack() {
        assertEquals(LocalDate.of(2024, 12, 14), PrivacyRules.retentionCutoff(LocalDate.of(2026, 12, 14), 24));
        assertEquals(LocalDate.of(2026, 2, 28), PrivacyRules.retentionCutoff(LocalDate.of(2026, 8, 31), 6));
    }
    @Test void lookupNeedsEmailOrPhone() {
        assertNotNull(PrivacyRules.lookupProblem("", ""));
        assertNotNull(PrivacyRules.lookupProblem(null, "123"));
        assertNotNull(PrivacyRules.lookupProblem("nonsense", null));
        assertNull(PrivacyRules.lookupProblem("a@b.co", null));
        assertNull(PrivacyRules.lookupProblem(null, "082 555 0101"));
    }
    @Test void digitsAndEmailAreNormalised() {
        assertEquals("27825550101", PrivacyRules.digits("+27 82 555-0101"));
        assertEquals("a@b.co", PrivacyRules.email("  A@B.co "));
        assertEquals("", PrivacyRules.digits(null));
    }
    @Test void phoneSpellingsMatchOnTheirLastNineDigits() {
        assertEquals(PrivacyRules.phoneKey("082 555 0101"), PrivacyRules.phoneKey("+27 82 555 0101"));
        assertEquals("825550101", PrivacyRules.phoneKey("0825550101"));
        assertEquals("1234567", PrivacyRules.phoneKey("123-4567"));
    }
    @Test void masksKeepNothingUseful() {
        assertEquals("t****@x.co.za", PrivacyRules.maskEmail("Thandi@x.co.za"));
        assertEquals("***0101", PrivacyRules.maskPhone("082 555 0101"));
        assertEquals("", PrivacyRules.maskEmail("nope"));
        assertEquals("", PrivacyRules.maskPhone("12"));
        assertEquals("t****@x.co.za / ***0101", PrivacyRules.subject("Thandi@x.co.za", "082 555 0101"));
        assertEquals("***0101", PrivacyRules.subject(null, "082 555 0101"));
    }
}
