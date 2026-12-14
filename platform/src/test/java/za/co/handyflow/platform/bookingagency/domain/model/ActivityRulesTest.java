package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.ActivityRules.Row;
import za.co.handyflow.platform.bookingagency.domain.model.ActivityRules.Summary;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ActivityRulesTest {

    private static Row row(String status, int day, int hour, String service, String staff) {
        return new Row(status, LocalDateTime.of(2026, 12, day, hour, 0), service, staff);
    }

    private final List<Row> rows = List.of(
            row("COMPLETED", 14, 10, "Haircut", "Nomsa"),   // Monday
            row("COMPLETED", 14, 10, "Haircut", "Sipho"),
            row("COMPLETED", 15, 11, "Colour", "Nomsa"),    // Tuesday
            row("NO_SHOW", 15, 10, "Haircut", "Nomsa"),
            row("CANCELLED", 16, 9, "Haircut", "Nomsa"),
            row("CONFIRMED", 17, 10, "Colour", "Sipho"));

    @Test void countsEachStatus() {
        Summary s = ActivityRules.summarise(rows);
        assertEquals(6, s.total());
        assertEquals(3, s.completed());
        assertEquals(1, s.noShow());
        assertEquals(1, s.cancelled());
        assertEquals(1, s.confirmed());
    }

    @Test void noShowRateIgnoresCancelledAndUpcoming() {
        assertEquals(25, ActivityRules.summarise(rows).noShowRatePercent());   // 1 of 4 that were due
        assertEquals(0, ActivityRules.summarise(List.of()).noShowRatePercent());
    }

    @Test void cancelledBookingsAreNotCountedAsWork() {
        Summary s = ActivityRules.summarise(rows);
        assertEquals("Haircut", s.byService().get(0).name());
        assertEquals(3, s.byService().get(0).count());          // not 4: the cancelled one is left out
        assertEquals(1, s.byWeekday()[2] == 0 ? 1 : 0);          // Wednesday (16th) had only the cancelled one
    }

    @Test void busiestHourAndWeekdays() {
        Summary s = ActivityRules.summarise(rows);
        assertEquals(10, s.busiestHour());
        assertEquals(2, s.byWeekday()[0]);   // Monday
        assertEquals(2, s.byWeekday()[1]);   // Tuesday
    }

    @Test void staffAreRankedByWorkDone() {
        Summary s = ActivityRules.summarise(rows);
        assertEquals("Nomsa", s.byStaff().get(0).name());
        assertEquals(3, s.byStaff().get(0).count());
    }

    @Test void emptyMonthHasNoBusiestHour() {
        assertNull(ActivityRules.summarise(List.of()).busiestHour());
    }
}
