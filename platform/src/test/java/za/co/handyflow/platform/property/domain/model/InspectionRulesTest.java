package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.domain.model.InspectionRules.*;

class InspectionRulesTest {
    private static Item item(String room, String name, Condition c, String cost) { return new Item(room, name, c, "", cost == null ? null : new BigDecimal(cost)); }

    @Test void conditions_parse_and_reject_unknowns() {
        assertEquals(Condition.NA, Condition.parse("n/a"));
        assertEquals(Condition.DAMAGED, Condition.parse(" damaged "));
        assertThrows(IllegalArgumentException.class, () -> Condition.parse("great"));
    }

    @Test void worse_means_lower_than_at_move_in() {
        var in = List.of(item("Lounge", "Walls", Condition.GOOD, null), item("Lounge", "Floor", Condition.FAIR, null), item("Kitchen", "Oven", Condition.NA, null));
        var out = List.of(item("lounge", "walls", Condition.DAMAGED, "850"), item("Lounge", "Floor", Condition.FAIR, "100"), item("Kitchen", "Oven", Condition.POOR, "300"), item("Bath", "Mirror", Condition.POOR, "200"));
        var c = compare(in, out);
        assertTrue(c.get(0).worse());          // GOOD -> DAMAGED, matched ignoring case
        assertFalse(c.get(1).worse());         // same
        assertFalse(c.get(2).worse());         // was N/A: not called worse
        assertFalse(c.get(3).worse());         // not on the move-in report
        assertEquals(new BigDecimal("850.00"), totalCost(c, true));   // only the one that got worse
        assertEquals(1, attention(c, true).size());
    }

    @Test void without_comparison_poor_and_damaged_count() {
        var rows = compare(List.of(), List.of(item("A", "x", Condition.POOR, "100"), item("A", "y", Condition.DAMAGED, "250.50"), item("A", "z", Condition.FAIR, "999")));
        assertEquals(new BigDecimal("350.50"), totalCost(rows, false));
        assertEquals(Condition.DAMAGED, attention(rows, false).get(0).now().condition());   // worst first
    }

    @Test void photo_rows_and_locking() {
        assertEquals("P7", photoRef(7));
        assertEquals(List.of(4, 4, 1), rows(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9), 4).stream().map(List::size).toList());
        assertTrue(editable("DRAFT")); assertFalse(editable("SIGNED"));
    }
}
