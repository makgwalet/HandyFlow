package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Needs the JPA entity classes, so it runs under Maven (not in the sandbox runner). */
class LeaseRolloverTest {
    private Lease lease(LocalDate end) {
        return Lease.create(TenantId.of(UUID.randomUUID()), UUID.randomUUID(), null, "Thandi", null, "t@x.co.za", null,
                LocalDate.of(2025, 1, 1), end, new BigDecimal("8500"), BigDecimal.ZERO, 1, BigDecimal.ZERO);
    }

    @Test
    void a_lease_past_its_end_rolls_to_month_to_month_and_stops_expiring() {
        Lease l = lease(LocalDate.now().minusDays(3));
        assertFalse(l.isExpiringSoon());
        l.recordExpiryNotice(30);
        l.rollToMonthToMonth(LocalDate.now());
        assertNull(l.getEndDate());
        assertTrue(l.isMonthToMonth());
        assertEquals(LocalDate.now(), l.getMonthToMonthSince());
        assertNull(l.getLastExpiryNoticeDays());
        assertTrue(l.isActive());
    }

    @Test
    void a_renewal_clears_the_last_notice_so_the_new_term_gets_its_own_notices() {
        Lease l = lease(LocalDate.now().plusDays(20));
        l.recordExpiryNotice(30);
        l.renew(LocalDate.now().plusDays(385), null, null);
        assertNull(l.getLastExpiryNoticeDays());
        assertNull(l.getMonthToMonthSince());
    }

    @Test
    void changing_the_end_date_starts_the_notices_again_but_the_same_end_date_does_not() {
        LocalDate end = LocalDate.now().plusDays(45);
        Lease l = lease(end);
        l.recordExpiryNotice(60);
        l.updateTerms(null, end, null, null, null);
        assertEquals(Integer.valueOf(60), l.getLastExpiryNoticeDays());
        l.updateTerms(null, end.plusMonths(6), null, null, null);
        assertNull(l.getLastExpiryNoticeDays());
    }

    @Test
    void lease_notes_are_kept() {
        Lease l = Lease.create(TenantId.of(UUID.randomUUID()), UUID.randomUUID(), null, "Thandi", null, null, null,
                LocalDate.of(2026, 1, 1), null, new BigDecimal("8500"), BigDecimal.ZERO, 1, null, " no pets ");
        assertEquals("no pets", l.getNotes());
    }
}
