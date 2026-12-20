package za.co.handyflow.platform.property.application.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.property.domain.model.InspectionRules.Condition;
import za.co.handyflow.platform.property.domain.model.InspectionRules.Item;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.application.document.PropertyDocBuilder.*;
import static za.co.handyflow.platform.property.domain.model.InspectionRules.compare;

class InspectionDocTest {
    private static final Landlord L = new Landlord("Sunrise Agency", null, List.of("1 Main Rd"), null, null, null, null, null, "Questions? Call us.");
    private static Item item(String r, String n, Condition c, String cost) { return new Item(r, n, c, "", cost == null ? null : new BigDecimal(cost)); }

    private static InspectionReportInput in(String type, String moveInNumber, boolean signed, Boolean present) {
        var moveIn = List.of(item("Lounge", "Walls", Condition.GOOD, null), item("Lounge", "Floor", Condition.GOOD, null));
        var now = List.of(item("Lounge", "Walls", Condition.DAMAGED, "850"), item("Lounge", "Floor", Condition.GOOD, null));
        return new InspectionReportInput(signed ? "IR-2026-00001" : null, type, LocalDate.of(2026, 12, 20), "Unit 1A", "Thandi Dlamini", signed, present, "", "Sipho", "12456", "310", 2,
                moveInNumber, compare(moveIn, now), Map.of("lounge|walls", List.of(1, 2)), List.of(new InspectionPhotoIn(1, "Lounge", "Crack", "data:image/jpeg;base64,AA==")),
                signed ? "Thandi Dlamini" : null, signed ? "Sipho" : null, signed ? Instant.parse("2026-12-20T12:00:00Z") : null);
    }

    @Test void move_out_compares_and_costs_what_got_worse() {
        var d = inspection(L, in("MOVE_OUT", "IR-2026-00000", true, true), Instant.parse("2026-12-20T12:00:00Z"));
        assertTrue(d.compare());
        assertEquals(1, d.attention().size());
        assertEquals("Good", d.attention().get(0).before());
        assertEquals("Damaged", d.attention().get(0).now());
        assertEquals("P1, P2", d.attention().get(0).photos());
        assertEquals("R850.00", d.totalCost());
        assertEquals("IR-2026-00001", d.head().number());
        assertEquals(1, d.rooms().size());
        assertEquals(1, d.photoRows().size());
        assertNotNull(d.signatures().get(1).signedLine());
    }

    @Test void move_in_has_no_comparison_and_a_draft_is_watermarked() {
        var d = inspection(L, in("MOVE_IN", null, false, null), Instant.now());
        assertFalse(d.compare());
        assertEquals("DRAFT", d.head().number());
        assertTrue(d.head().hasWatermark());
        assertNull(d.signatures().get(0).signedLine());
    }

    @Test void absent_tenant_is_said_plainly() {
        var d = inspection(L, in("MOVE_OUT", "X", true, false), Instant.now());
        assertTrue(d.declaration().contains("did not attend"));
        assertNull(d.signatures().get(1).signedLine());
    }
}
