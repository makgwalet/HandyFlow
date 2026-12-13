package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CapacityRulesTest {

    private static final UUID P1 = UUID.randomUUID(), P2 = UUID.randomUUID();
    private static final LocalDate MON = LocalDate.of(2026, 12, 14);

    private static CapacityRules.Alloc a(String key, UUID p, int pct, LocalDate s, LocalDate e) {
        return new CapacityRules.Alloc(key, key, "Foreman", p, p == P1 ? "P1" : "P2", new BigDecimal(pct), s, e);
    }

    @Test void mondayAndWeeks() {
        assertEquals(MON, CapacityRules.mondayOf(LocalDate.of(2026, 12, 18)));
        assertEquals(MON, CapacityRules.mondayOf(MON));
        assertEquals(12, CapacityRules.clampWeeks(null));
        assertEquals(4, CapacityRules.clampWeeks(1));
        assertEquals(26, CapacityRules.clampWeeks(99));
    }

    @Test void levels() {
        assertEquals("NONE", CapacityRules.level(0));
        assertEquals("LOW", CapacityRules.level(50));
        assertEquals("OK", CapacityRules.level(80));
        assertEquals("FULL", CapacityRules.level(100));
        assertEquals("OVER", CapacityRules.level(101));
    }

    @Test void overlappingProjectsAddUpAndFlagOver() {
        List<CapacityRules.Person> r = CapacityRules.build(List.of(
                a("ann", P1, 60, MON, MON.plusWeeks(3).plusDays(6)),
                a("ann", P2, 60, MON.plusWeeks(2), null)), MON.plusDays(2), 4);
        assertEquals(1, r.size());
        CapacityRules.Person p = r.get(0);
        assertEquals(4, p.weeks().size());
        assertEquals(60, p.weeks().get(0).pct());
        assertEquals(60, p.weeks().get(1).pct());
        assertEquals(120, p.weeks().get(2).pct());
        assertEquals("OVER", p.weeks().get(2).level());
        assertEquals(2, p.weeks().get(2).shares().size());
        assertEquals(120, p.peak());
        assertEquals(2, p.overWeeks());
    }

    @Test void edgesAndIgnoredRows() {
        // ends on the Sunday before the window, so does not touch it; no start date and zero percent are ignored
        List<CapacityRules.Person> r = CapacityRules.build(List.of(
                a("bob", P1, 100, MON.minusWeeks(3), MON.minusDays(1)),
                a("cat", P1, 100, null, null),
                a("dan", P1, 0, MON, null),
                a("eve", P1, 100, MON.plusWeeks(3).plusDays(6), null)), MON, 4);
        assertEquals(1, r.size());
        assertEquals("eve", r.get(0).key());
        assertEquals(0, r.get(0).weeks().get(2).pct());
        assertEquals(100, r.get(0).weeks().get(3).pct());
    }

    @Test void sortedMostBookedFirst() {
        List<CapacityRules.Person> r = CapacityRules.build(List.of(
                a("zed", P1, 40, MON, null), a("amy", P1, 90, MON, null), a("bea", P2, 90, MON, null)), MON, 4);
        assertEquals(List.of("amy", "bea", "zed"), r.stream().map(CapacityRules.Person::key).toList());
    }
}
