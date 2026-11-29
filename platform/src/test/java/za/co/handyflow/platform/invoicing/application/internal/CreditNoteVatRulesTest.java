package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteVatRules.Line;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CreditNoteVatRulesTest {
    private static BigDecimal n(String s) { return new BigDecimal(s); }

    @Test void aSingleRateInvoiceGivesThatRateWhateverTheDefaultIsToday() {
        // issued at 14%: a credit now must also be at 14%
        assertEquals(n("14.00"), CreditNoteVatRules.rate(null, n("1000"), n("140"), List.of(new Line(n("14"), n("1000")))));
        assertEquals(n("0.00"), CreditNoteVatRules.rate(null, n("1000"), n("0"), List.of(new Line(n("0"), n("1000")))));
    }

    @Test void aDifferentRateThanTheInvoiceWasIssuedAtIsRefused() {
        var e = assertThrows(IllegalArgumentException.class, () -> CreditNoteVatRules.rate(n("15"), n("1000"), n("140"), List.of(new Line(n("14"), n("1000")))));
        assertTrue(e.getMessage().contains("14%"));
    }

    @Test void aMixedInvoiceGivesTheBlendedRateOrAnyRateOnItsLines() {
        var lines = List.of(new Line(n("15"), n("800")), new Line(n("0"), n("200")));
        assertEquals(n("12.00"), CreditNoteVatRules.rate(null, n("1000"), n("120"), lines));
        assertEquals(n("15.00"), CreditNoteVatRules.rate(n("15"), n("1000"), n("120"), lines));
        assertEquals(n("0.00"), CreditNoteVatRules.rate(n("0"), n("1000"), n("120"), lines));
        assertEquals(n("12.00"), CreditNoteVatRules.rate(n("12"), n("1000"), n("120"), lines));
        assertThrows(IllegalArgumentException.class, () -> CreditNoteVatRules.rate(n("10"), n("1000"), n("120"), lines));
    }

    @Test void emptyNoteLinesDoNotCountAsARate() {
        var lines = List.of(new Line(n("15"), n("1000")), new Line(n("0"), n("0")));
        assertEquals(n("15.00"), CreditNoteVatRules.rate(null, n("1000"), n("150"), lines));
    }
}
