package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.QuoteBillingRules;
import za.co.handyflow.platform.invoicing.domain.model.QuoteBillingRules.QuoteLine;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class QuoteBillingTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final List<QuoteLine> LINES = List.of(new QuoteLine(0, "Paint", d("1000.00")), new QuoteLine(1, "Labour", d("333.33")));
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/" + rel)); }

    @Test void aDepositTakesThatShareOfEveryLine() {
        var p = QuoteBillingRules.pieces(LINES, d("30"), d("0"), Map.of());
        assertEquals(2, p.size());
        assertEquals(d("300.00"), p.get(0).net());
        assertEquals(d("100.00"), p.get(1).net());       // 99.999 rounds to the cent
        assertEquals("Deposit 30%: Paint", p.get(0).description());
    }

    @Test void theLastPartTakesWhatIsLeftSoThePartsAddUpToTheQuote() {
        var dep = QuoteBillingRules.pieces(LINES, d("30"), d("0"), Map.of());
        Map<Integer, BigDecimal> billed = Map.of(0, dep.get(0).net(), 1, dep.get(1).net());
        var last = QuoteBillingRules.pieces(LINES, d("70"), d("30"), billed);
        assertEquals(d("700.00"), last.get(0).net());
        assertEquals(d("233.33"), last.get(1).net());
        assertEquals(d("1333.33"), dep.get(0).net().add(dep.get(1).net()).add(last.get(0).net()).add(last.get(1).net()));
        assertEquals("Balance: Paint", last.get(0).description());
    }

    @Test void aMiddlePartIsNotCalledADeposit() {
        var p = QuoteBillingRules.pieces(LINES, d("20"), d("30"), Map.of(0, d("300.00"), 1, d("100.00")));
        assertEquals("Part 20%: Paint", p.get(0).description());
    }

    @Test void aLineWithNothingLeftIsLeftOut() {
        var last = QuoteBillingRules.pieces(LINES, d("50"), d("50"), Map.of(0, d("1000.00"), 1, d("166.67")));
        assertEquals(1, last.size());
        assertEquals(1, last.get(0).sortOrder());
        assertThrows(IllegalArgumentException.class, () -> QuoteBillingRules.pieces(LINES, d("50"), d("50"), Map.of(0, d("1000.00"), 1, d("333.33"))));
    }

    @Test void onlyWhatIsLeftCanBeInvoiced() {
        assertNull(QuoteBillingRules.problem(d("30"), d("0"), "ACCEPTED"));
        assertNull(QuoteBillingRules.problem(d("70"), d("30"), "ACCEPTED"));
        assertEquals("Only 70% of this quote is left to invoice", QuoteBillingRules.problem(d("80"), d("30"), "ACCEPTED"));
        assertEquals("This quote has already been invoiced in full", QuoteBillingRules.problem(d("10"), d("100"), "ACCEPTED"));
        assertNotNull(QuoteBillingRules.problem(d("0"), d("0"), "ACCEPTED"));
        assertNotNull(QuoteBillingRules.problem(d("-5"), d("0"), "ACCEPTED"));
        assertNotNull(QuoteBillingRules.problem(null, d("0"), "ACCEPTED"));
        assertNotNull(QuoteBillingRules.problem(d("10.555"), d("0"), "ACCEPTED"));
        assertEquals("Only an accepted quote can be invoiced", QuoteBillingRules.problem(d("10"), d("0"), "SENT"));
    }

    @Test void theLastPartIsRecognised() {
        assertTrue(QuoteBillingRules.isFinal(d("70"), d("30")));
        assertFalse(QuoteBillingRules.isFinal(d("60"), d("30")));
        assertTrue(QuoteBillingRules.isFinal(d("100"), null));
        assertTrue(QuoteBillingRules.partlyBilled(d("30")));
        assertFalse(QuoteBillingRules.partlyBilled(d("0")));
        assertFalse(QuoteBillingRules.partlyBilled(d("100")));
    }

    @Test void theServiceLocksChecksAndRecordsBeforeMarkingTheQuoteInvoiced() throws Exception {
        String s = read("java/za/co/handyflow/platform/invoicing/application/internal/QuoteService.java");
        int lock = s.indexOf("FOR UPDATE"), check = s.indexOf("QuoteBillingRules.problem("), save = s.indexOf("invoiceRepository.save(invoice);", check),
                rec = s.indexOf("INSERT INTO inv_quote_billing"), mark = s.indexOf("if (wholeQuote) {\n            quote.markInvoiced();");
        assertTrue(lock > 0 && lock < check && check < save && save < rec && rec < mark);
        assertTrue(s.contains("i.status <> 'CANCELLED'"), "a voided deposit gives its share back");
        assertTrue(s.contains("Part of this quote has already been invoiced. Invoice the balance instead."));
    }

    @Test void theEndpointsKeepTheirPermissions() throws Exception {
        String c = read("java/za/co/handyflow/platform/invoicing/api/QuoteController.java");
        int a = c.indexOf("@PostMapping(\"/{id}/convert-to-invoice\")"), b = c.indexOf("@GetMapping(\"/{id}/billing\")");
        assertTrue(c.substring(a, a + 120).contains("hasAuthority('INVOICE_CREATE')"));
        assertTrue(c.substring(b, b + 120).contains("hasAuthority('INVOICE_READ')"));
        assertTrue(c.contains("@RequestBody(required = false) PortionBody body"));
    }

    @Test void theMigrationStopsAnInvoiceBeingCountedTwice() throws Exception {
        String m = read("resources/db/migration/V1000__quote_progress_billing.sql");
        assertTrue(m.contains("invoice_id UUID NOT NULL UNIQUE") && m.contains("percent > 0 AND percent <= 100"));
    }
}
