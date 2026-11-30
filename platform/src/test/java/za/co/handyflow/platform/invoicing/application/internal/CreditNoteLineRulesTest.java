package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteLineRules.Line;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteLineRules.Pick;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CreditNoteLineRulesTest {
    private static final UUID PAINT = UUID.randomUUID(), LABOUR = UUID.randomUUID(), ZERO = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final List<Line> LINES = List.of(
            new Line(PAINT, "Paint", d("4"), d("400.00"), d("60.00")),
            new Line(LABOUR, "Labour", d("2.5"), d("250.00"), d("37.50")),
            new Line(ZERO, "Export goods", d("1"), d("100.00"), d("0.00")));

    @Test void aWholeLineIsCreditedAtItsOwnVat() {
        var r = CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("4"))));
        assertEquals(d("400.00"), r.subtotal()); assertEquals(d("60.00"), r.vat());
        assertEquals("4 x Paint", r.text());
    }

    @Test void partOfTheQuantityIsCreditedInProportion() {
        var r = CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("1")), new Pick(LABOUR, d("0.5"))));
        assertEquals(d("150.00"), r.subtotal());           // 100 + 50
        assertEquals(d("22.50"), r.vat());                 // 15 + 7.50
        assertEquals("1 x Paint; 0.5 x Labour", r.text());
    }

    @Test void mixedRatesKeepTheirOwnVat() {
        var r = CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("2")), new Pick(ZERO, d("1"))));
        assertEquals(d("300.00"), r.subtotal()); assertEquals(d("30.00"), r.vat());
    }

    @Test void oddQuantitiesRoundToTheCent() {
        var r = CreditNoteLineRules.fromLines(List.of(new Line(PAINT, "Cable", d("3"), d("100.00"), d("15.00"))), List.of(new Pick(PAINT, d("1"))));
        assertEquals(d("33.33"), r.subtotal()); assertEquals(d("5.00"), r.vat());
    }

    @Test void thingsThatCannotBeCreditedAreRefusedWithAReason() {
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, List.of()));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, null));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, List.of(new Pick(UUID.randomUUID(), d("1")))));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("0")))));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("5")))));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("1")), new Pick(PAINT, d("1")))));
        try { CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("5")))); assertTrue(false, "expected a refusal"); }
        catch (IllegalArgumentException e) { assertTrue(e.getMessage().contains("invoiced for 4"), e.getMessage()); }
    }

    @Test void theNoteTextStaysShort() {
        var many = new Line(PAINT, "x".repeat(2000), d("1"), d("10.00"), d("1.50"));
        assertTrue(CreditNoteLineRules.fromLines(List.of(many), List.of(new Pick(PAINT, d("1")))).text().length() <= CreditNoteLineRules.MAX_TEXT);
    }
}
