package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.*;

class ContractClockTest {
    @Test
    void todayIsTheJohannesburgDate() {
        LocalDate expected = LocalDate.now(ZoneId.of("Africa/Johannesburg"));
        LocalDate got = ContractClock.today();
        assertTrue(got.equals(expected) || got.equals(expected.plusDays(1)) || got.equals(expected.minusDays(1)));
        assertEquals("Africa/Johannesburg", ContractClock.ZONE.getId());
    }
}
