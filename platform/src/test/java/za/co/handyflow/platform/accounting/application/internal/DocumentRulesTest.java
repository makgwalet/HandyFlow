package za.co.handyflow.platform.accounting.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.DocumentRules.Line;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.invoicing.application.internal.DocumentRules.*;

class DocumentRulesTest {

    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static Line line(String qty, String price, String vat) { return new Line("Item", "each", n(qty), n(price), n(vat)); }

    // These vectors are repeated in the web tests (billing.logic.test.ts) so the screen and the server agree on every cent.
    @Test void aLineIsRoundedHalfUpToTheCentAndSoIsItsVat() {
        assertEquals(n("99.99"), lineTotal(n("3"), n("33.33")));
        assertEquals(n("15.00"), lineVat(n("99.99"), n("15")));        // 14.9985
        assertEquals(n("0.02"), lineTotal(n("0.5"), n("0.03")));       // 0.015 rounds up
        assertEquals(n("0.01"), lineVat(n("0.05"), n("15")));          // 0.0075 rounds up
        assertEquals(n("1.51"), lineTotal(n("1.5"), n("1.005")));      // 1.5075 rounds to 1.51
    }

    @Test void vatIsWorkedOutLineByLineNotOnTheWholeDocument() {
        // Three lines of R0.10 at 15%: each VAT is 0.015 -> 0.02, so 0.06. On the whole (0.30) it would be 0.045 -> 0.05.
        Totals t = totals(List.of(line("1", "0.10", "15"), line("1", "0.10", "15"), line("1", "0.10", "15")));
        assertEquals(n("0.30"), t.subtotal());
        assertEquals(n("0.06"), t.vat());
        assertEquals(n("0.36"), t.total());
    }

    @Test void totalsOfAMixedDocument() {
        Totals t = totals(List.of(line("2", "100", "15"), line("1", "50", "0"), line("3", "33.33", "15")));
        assertEquals(n("349.99"), t.subtotal());
        assertEquals(n("45.00"), t.vat());       // 30.00 + 0 + 15.00
        assertEquals(n("394.99"), t.total());
    }

    @Test void aCompanyThatIsNotRegisteredChargesNoVatWhateverIsAsked() {
        assertEquals(n("0.00"), lineRate(false, n("15"), n("15"), null));
        assertEquals(n("0.00"), lineRate(false, n("15"), null, n("15")));
        assertEquals(n("0.00"), lineRate(false, n("15"), n("100"), null));
    }

    @Test void aRegisteredCompanyChargesItsStandardRateOrZero() {
        assertEquals(n("15.00"), lineRate(true, n("15"), null, null));
        assertEquals(n("15.00"), lineRate(true, n("15"), n("15"), null));
        assertEquals(n("0.00"), lineRate(true, n("15"), n("0"), null));
        assertEquals(n("0.00"), lineRate(true, n("15"), null, n("0")));
    }

    @Test void aStaleCatalogueRateDoesNotOverrideTheCurrentStandardRate() {
        assertEquals(n("15.00"), lineRate(true, n("15"), null, n("14")));
    }

    @Test void anyOtherRateIsRefusedForARegisteredCompany() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> lineRate(true, n("15"), n("10"), null));
        assertTrue(e.getMessage().contains("0% or the company's standard rate of 15%"));
        assertThrows(IllegalArgumentException.class, () -> lineRate(true, n("15"), n("100"), null));
    }

    @Test void aLineNeedsADescriptionQuantityAndPrice() {
        assertTrue(linesProblem(List.of(new Line(" ", "each", n("1"), n("1"), n("15"))), true).contains("Line 1 needs a description"));
        assertTrue(linesProblem(List.of(new Line("x", "each", n("0"), n("1"), n("15"))), true).contains("quantity above zero"));
        assertTrue(linesProblem(List.of(new Line("x", "each", n("1"), n("-1"), n("15"))), true).contains("unit price"));
        assertTrue(linesProblem(List.of(line("1", "1", "15"), new Line("x", "each", null, n("1"), n("15"))), true).startsWith("Line 2"));
    }

    @Test void moreThanTwoDecimalsAreRefusedButTrailingZerosAreFine() {
        assertTrue(linesProblem(List.of(line("1", "10.001", "15")), true).contains("price with more than two"));
        assertTrue(linesProblem(List.of(line("1.005", "10", "15")), true).contains("quantity with more than two"));
        assertNull(linesProblem(List.of(line("1.500", "10.100", "15")), true));
    }

    @Test void lengthsAndCountAreCappedToTheColumns() {
        assertTrue(linesProblem(List.of(new Line("x".repeat(501), "each", n("1"), n("1"), n("15"))), true).contains("500"));
        assertNull(linesProblem(List.of(new Line("x".repeat(500), "each", n("1"), n("1"), n("15"))), true));
        assertTrue(linesProblem(List.of(new Line("x", "u".repeat(51), n("1"), n("1"), n("15"))), true).contains("50"));
        assertTrue(linesProblem(java.util.Collections.nCopies(201, line("1", "1", "15")), true).contains("200"));
    }

    @Test void noLinesIsFineForADraftButNotWhenOneIsNeeded() {
        assertNull(linesProblem(null, false));
        assertNull(linesProblem(List.of(), false));
        assertEquals("Add at least one line item", linesProblem(List.of(), true));
    }

    @Test void aClientAndATitleAreRequired() {
        assertNotNull(clientProblem(null, " "));
        assertNotNull(clientProblem(null, null));
        assertNull(clientProblem(UUID.randomUUID(), null));
        assertNull(clientProblem(null, "Walk-in Joe"));
        assertNotNull(titleProblem(null));
        assertNotNull(titleProblem("  "));
        assertNotNull(titleProblem("t".repeat(256)));
        assertNull(titleProblem("t".repeat(255)));
    }

    @Test void onlyADraftCanBeEdited() {
        assertNull(editProblem("DRAFT", "invoice"));
        assertEquals("Only a draft invoice can be edited. This one is partially paid", editProblem("PARTIALLY_PAID", "invoice"));
        assertTrue(editProblem("SENT", "quote").startsWith("Only a draft quote"));
    }

    @Test void anInvoiceIsEmailedOnlyOnceIssuedAndWithAnAddress() {
        assertEquals("Issue the invoice before emailing it", sendProblem("DRAFT", "a@b.co"));
        assertEquals("A cancelled invoice cannot be emailed", sendProblem("CANCELLED", "a@b.co"));
        assertTrue(sendProblem("ISSUED", null).contains("no email address"));
        assertTrue(sendProblem("ISSUED", " ").contains("no email address"));
        assertTrue(sendProblem("OVERDUE", "nope").contains("not valid"));
        assertNull(sendProblem("ISSUED", "a@b.co"));
        assertNull(sendProblem("PAID", "a@b.co"));
    }

    @Test void moneyIsShownWithThousandsAndTwoDecimals() {
        assertEquals("R 1,234.50", money(n("1234.5")));
        assertEquals("R 0.00", money(BigDecimal.ZERO));
    }
}
