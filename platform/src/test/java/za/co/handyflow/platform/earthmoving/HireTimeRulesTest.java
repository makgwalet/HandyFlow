package za.co.handyflow.platform.earthmoving;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.earthmoving.domain.model.HireTimeRules;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class HireTimeRulesTest {
    static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    static final Instant NOW = Instant.parse("2026-12-08T09:00:00Z");

    @Test void todayMeansNow() {
        assertEquals(NOW, HireTimeRules.effective(TODAY, true, TODAY, NOW, ZONE));
        assertEquals(NOW, HireTimeRules.effective(null, false, TODAY, NOW, ZONE));
    }

    @Test void aPastDayUsesAFixedTimeThatDayInSouthAfrica() {
        assertEquals(LocalDate.of(2026, 12, 1), HireTimeRules.effective(LocalDate.of(2026, 12, 1), true, TODAY, NOW, ZONE).atZone(ZONE).toLocalDate());
        assertEquals(8, HireTimeRules.effective(LocalDate.of(2026, 12, 1), true, TODAY, NOW, ZONE).atZone(ZONE).getHour());
        assertEquals(17, HireTimeRules.effective(LocalDate.of(2026, 12, 1), false, TODAY, NOW, ZONE).atZone(ZONE).getHour());
    }

    @Test void theFutureAndTheTooOldAreRefused() {
        assertNotNull(HireTimeRules.problem(TODAY.plusDays(1), TODAY, null, "on-hire"));
        assertNotNull(HireTimeRules.problem(TODAY.minusDays(15), TODAY, null, "on-hire"));
        assertNull(HireTimeRules.problem(TODAY.minusDays(14), TODAY, null, "on-hire"));
        assertNull(HireTimeRules.problem(null, TODAY, null, "on-hire"));
    }

    @Test void aDateBeforeTheFloorIsRefused() {
        assertNotNull(HireTimeRules.problem(TODAY.minusDays(3), TODAY, TODAY.minusDays(2), "off-hire"));
        assertNull(HireTimeRules.problem(TODAY.minusDays(2), TODAY, TODAY.minusDays(2), "off-hire"));
    }

    @Test void aRepairedMachineBackWithTheSameCustomerCarriesOnTheHire() {
        UUID customer = UUID.randomUUID();
        assertTrue(HireTimeRules.continues("BREAKDOWN", NOW.minusSeconds(86400L * 3), customer, customer, NOW));
        assertTrue(HireTimeRules.continues("MAINTENANCE", NOW.minusSeconds(86400L * 29), customer, customer, NOW));
    }

    @Test void aNormalReturnAnotherCustomerOrAnOldBreakdownStartsAFreshHire() {
        UUID customer = UUID.randomUUID();
        assertFalse(HireTimeRules.continues("AVAILABLE", NOW.minusSeconds(86400L), customer, customer, NOW));
        assertFalse(HireTimeRules.continues("BREAKDOWN", NOW.minusSeconds(86400L), customer, UUID.randomUUID(), NOW));
        assertFalse(HireTimeRules.continues("BREAKDOWN", NOW.minusSeconds(86400L * 40), customer, customer, NOW));
        assertFalse(HireTimeRules.continues("BREAKDOWN", NOW.minusSeconds(86400L), null, null, NOW));
    }
}
