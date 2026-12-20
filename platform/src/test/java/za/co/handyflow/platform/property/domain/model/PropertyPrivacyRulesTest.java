package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PropertyPrivacyRulesTest {
    @Test void id_number_is_masked() {
        assertEquals("800101*****87", PropertyPrivacyRules.maskId("8001015009087"));
        assertNull(PropertyPrivacyRules.maskId(null));
        assertNull(PropertyPrivacyRules.maskId("  "));
        assertEquals("*******", PropertyPrivacyRules.maskId("1234567"));
        assertEquals("AB*****89", PropertyPrivacyRules.maskId("AB1234589"));
    }

    @Test void retention_runs_from_the_lease_end() {
        assertEquals(LocalDate.of(2031, 3, 31), PropertyPrivacyRules.keepUntil(LocalDate.of(2026, 3, 31), 5));
    }

    @Test void only_ended_unowing_leases_past_retention_are_anonymised() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        LocalDate old = LocalDate.of(2021, 6, 30);
        assertTrue(PropertyPrivacyRules.dueForAnonymising("EXPIRED", old, false, 5, today, false));
        assertTrue(PropertyPrivacyRules.dueForAnonymising("TERMINATED", old, false, 5, today, false));
        assertFalse(PropertyPrivacyRules.dueForAnonymising("ACTIVE", old, false, 5, today, false));
        assertFalse(PropertyPrivacyRules.dueForAnonymising("EXPIRED", old, true, 5, today, false));
        assertFalse(PropertyPrivacyRules.dueForAnonymising("EXPIRED", old, false, 5, today, true));
        assertFalse(PropertyPrivacyRules.dueForAnonymising("EXPIRED", LocalDate.of(2022, 1, 1), false, 5, today, false));
        assertFalse(PropertyPrivacyRules.dueForAnonymising("EXPIRED", null, false, 5, today, false));
        // exactly five years after the end is still kept; the day after it is not
        assertFalse(PropertyPrivacyRules.dueForAnonymising("EXPIRED", today.minusYears(5), false, 5, today, false));
        assertTrue(PropertyPrivacyRules.dueForAnonymising("EXPIRED", today.minusYears(5).minusDays(1), false, 5, today, false));
    }

    @Test void approval_limits() {
        assertFalse(PropertyPrivacyRules.overLimit(null, new BigDecimal("999999")));
        assertFalse(PropertyPrivacyRules.overLimit(new BigDecimal("500"), new BigDecimal("500")));
        assertTrue(PropertyPrivacyRules.overLimit(new BigDecimal("500"), new BigDecimal("500.01")));
        assertFalse(PropertyPrivacyRules.rentChangeNeedsApproval(false, new BigDecimal("8000"), new BigDecimal("9000")));
        assertFalse(PropertyPrivacyRules.rentChangeNeedsApproval(true, new BigDecimal("8000.00"), new BigDecimal("8000")));
        assertTrue(PropertyPrivacyRules.rentChangeNeedsApproval(true, new BigDecimal("8000"), new BigDecimal("8100")));
        assertFalse(PropertyPrivacyRules.rentChangeNeedsApproval(true, new BigDecimal("8000"), null));
    }

    @Test void renewed_and_escalated_rent_follow_the_lease() {
        java.math.BigDecimal r = new java.math.BigDecimal("10000.00");
        assertEquals(new java.math.BigDecimal("10800.00"), PropertyPrivacyRules.renewedRent(r, new java.math.BigDecimal("8"), null));
        assertEquals(new java.math.BigDecimal("9000"), PropertyPrivacyRules.renewedRent(r, new java.math.BigDecimal("8"), new java.math.BigDecimal("9000")));
        assertEquals(r, PropertyPrivacyRules.renewedRent(r, java.math.BigDecimal.ZERO, null));        // no increase: same rent, so no approval needed
        assertEquals(new java.math.BigDecimal("10500.00"), PropertyPrivacyRules.escalatedRent(r, new java.math.BigDecimal("5"), null));
        assertNull(PropertyPrivacyRules.escalatedRent(r, null, null));
        assertFalse(PropertyPrivacyRules.rentChangeNeedsApproval(true, r, PropertyPrivacyRules.renewedRent(r, null, null)));
        assertTrue(PropertyPrivacyRules.rentChangeNeedsApproval(true, r, PropertyPrivacyRules.renewedRent(r, new java.math.BigDecimal("8"), null)));
    }
}
