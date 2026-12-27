package za.co.handyflow.platform.measures.application;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.measures.application.DailySums.Days;
import za.co.handyflow.platform.measures.application.MeasureSql.Ask;
import za.co.handyflow.platform.measures.application.Schedules.Frequency;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Unit;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MeasureRulesTest {

    private static LocalDate d(String s) { return LocalDate.parse(s); }

    private static String range(Periods p, String today, boolean whole) { var r = p.on(d(today), whole); return r.from() + " " + r.to() + " | " + r.previousFrom() + " " + r.previousTo(); }

    @Test @DisplayName("A period that is still running is compared with the same days of the one before")
    void periods() {
        assertEquals("2026-12-01 2026-12-27 | 2026-11-01 2026-11-27", range(Periods.THIS_MONTH, "2026-12-27", false));
        assertEquals("2026-12-01 2026-12-27 | 2026-11-01 2026-11-30", range(Periods.THIS_MONTH, "2026-12-27", true));
        assertEquals("2027-03-01 2027-03-31 | 2027-02-01 2027-02-28", range(Periods.THIS_MONTH, "2027-03-31", false));
        assertEquals("2026-12-01 2026-12-31 | 2026-11-01 2026-11-30", range(Periods.LAST_MONTH, "2027-01-01", false));
        assertEquals("2026-12-21 2026-12-27 | 2026-12-14 2026-12-20", range(Periods.THIS_WEEK, "2026-12-27", false));
        assertEquals("2026-12-14 2026-12-20 | 2026-12-07 2026-12-13", range(Periods.LAST_WEEK, "2026-12-27", false));
        assertEquals("2026-10-01 2026-11-30 | 2026-07-01 2026-08-30", range(Periods.THIS_QUARTER, "2026-11-30", false));
        assertEquals("2026-07-01 2026-09-30 | 2026-04-01 2026-06-30", range(Periods.LAST_QUARTER, "2026-12-27", false));
        assertEquals("2028-01-01 2028-02-29 | 2027-01-01 2027-02-28", range(Periods.THIS_YEAR, "2028-02-29", false));
        assertEquals("2025-01-01 2025-12-31 | 2024-01-01 2024-12-31", range(Periods.LAST_YEAR, "2026-12-27", false));
        assertEquals("2026-11-28 2026-12-27 | 2026-10-29 2026-11-27", range(Periods.LAST_30_DAYS, "2026-12-27", false));
        var chosen = Periods.chosen(d("2026-12-01"), d("2026-12-10"));
        assertEquals("2026-11-21 2026-11-30", chosen.previousFrom() + " " + chosen.previousTo());
        assertThrows(HandyFlowException.class, () -> Periods.chosen(d("2026-12-01"), null));
        assertThrows(HandyFlowException.class, () -> Periods.chosen(d("2010-12-01"), d("2026-12-01")));
        assertEquals(Periods.THIS_MONTH, Periods.of(" "));
    }

    @Test @DisplayName("Values go into a query as parameters, and a day begins at midnight of the company")
    void sql() {
        UUID place = UUID.randomUUID();
        Ask all = new Ask(TenantId.of(UUID.randomUUID()), d("2026-12-01"), d("2026-12-31"), d("2026-12-27"), Instant.parse("2026-12-27T10:00:00Z"), ZoneId.of("Africa/Johannesburg"), null);
        Ask one = new Ask(all.tenant(), all.from(), all.to(), all.today(), all.now(), all.zone(), Set.of(place));
        MeasureSql q = MeasureSql.of("SELECT x::date FROM t WHERE a >= :start AND a < :end AND {in:COALESCE(p, q)}", one);
        assertEquals("SELECT x::date FROM t WHERE a >= CAST(? AS timestamptz) AND a < CAST(? AS timestamptz) AND (COALESCE(p, q)) = ANY(CAST(? AS uuid[]))", q.sql());
        assertEquals(List.of("2026-11-30T22:00:00Z", "2026-12-31T22:00:00Z", "{" + place + "}"), q.args());
        assertEquals("WHERE TRUE", MeasureSql.of("WHERE {in:p}", all).sql());
        assertThrows(IllegalStateException.class, () -> MeasureSql.of("WHERE a = :person", all));
        Ask nothing = new Ask(all.tenant(), all.from(), all.to(), all.today(), all.now(), all.zone(), Set.of());
        assertTrue(MeasureSql.of("{in:p}", nothing).args().contains("{}"), "no place is not the same as every place");
        // Whoever writes a measure can forget the places in it; the records are limited all the same.
        MeasureSql r = MeasureSql.records(new Measure("fuel.x-y", "X").rows("SELECT 1"), one);
        assertTrue(r.sql().endsWith("m.place = ANY(CAST(? AS uuid[]))"));
    }

    @Test @DisplayName("Days that changed are read in few pieces, and none is left out")
    void pieces() {
        List<Days> scattered = new ArrayList<>();
        for (int i = 0; i < 200; i++) scattered.add(new Days(d("2026-01-01").plusDays(i * 3L), d("2026-01-01").plusDays(i * 3L)));
        List<Days> few = DailySums.pieces(scattered);
        assertTrue(few.size() <= 20);
        for (Days x : scattered) assertTrue(few.stream().anyMatch(p -> !p.from().isAfter(x.from()) && !p.to().isBefore(x.to())));
        assertEquals(List.of(new Days(d("2026-01-01"), d("2026-01-03"))), DailySums.pieces(List.of(new Days(d("2026-01-01"), d("2026-01-01")), new Days(d("2026-01-02"), d("2026-01-02")), new Days(d("2026-01-03"), d("2026-01-03")))));
        assertEquals(List.of(), DailySums.pieces(List.of()));
    }

    @Test @DisplayName("The next day of a schedule is always after today")
    void next() {
        assertEquals(d("2026-12-28"), Schedules.next(Frequency.DAILY, 1, d("2026-12-27")));
        assertEquals(d("2026-12-28"), Schedules.next(Frequency.WEEKLY, 1, d("2026-12-27")));
        assertEquals(d("2027-01-04"), Schedules.next(Frequency.WEEKLY, 1, d("2026-12-28")));
        assertEquals(d("2027-01-28"), Schedules.next(Frequency.MONTHLY, 28, d("2026-12-28")));
        assertEquals(d("2026-12-28"), Schedules.next(Frequency.MONTHLY, 28, d("2026-12-27")));
    }

    @Test @DisplayName("Figures are text with the decimals of their unit")
    void words() {
        assertEquals("1234.50", Figures.say(Unit.MONEY, new BigDecimal("1234.495")));
        assertEquals("-27.8", Figures.say(Unit.LITRES, new BigDecimal("-27.75")));
        assertEquals("3", Figures.say(Unit.COUNT, BigDecimal.valueOf(3)));
        assertEquals("100", Records.say(Measure.Shown.NUMBER, new BigDecimal("100.000")));
        assertEquals("0.5", Records.say(Measure.Shown.NUMBER, new BigDecimal("0.500")));
    }

    @Test @DisplayName("A measure that is not finished stops the start of the server")
    void unfinished() {
        Measure m = new Measure("fuel.x-y", "X");
        assertFalse(m.problems().isEmpty());
        assertFalse(m.allowed(Set.of("ANYTHING")), "without a right in it nobody sees it");
        assertThrows(IllegalArgumentException.class, () -> new Measure("Fuel margin", "X"));
        m.needs("A", "B").needs("C");
        assertTrue(m.allowed(Set.of("B", "C")));
        assertFalse(m.allowed(Set.of("A", "B")));
    }
}
