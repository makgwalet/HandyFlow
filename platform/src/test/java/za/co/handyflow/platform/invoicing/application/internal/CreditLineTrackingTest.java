package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteLineRules.Line;
import za.co.handyflow.platform.invoicing.application.internal.CreditNoteLineRules.Pick;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CreditLineTrackingTest {
    private static final UUID PAINT = UUID.randomUUID(), LABOUR = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final List<Line> LINES = List.of(
            new Line(PAINT, "Paint", d("4"), d("400.00"), d("60.00")),
            new Line(LABOUR, "Labour", d("2"), d("200.00"), d("30.00")));
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/" + rel)); }
    private static String refusal(Map<UUID, BigDecimal> done, Pick... p) {
        try { CreditNoteLineRules.fromLines(LINES, List.of(p), done); return null; } catch (IllegalArgumentException e) { return e.getMessage(); }
    }

    @Test void whatIsLeftCanStillBeCredited() {
        var r = CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("1"))), Map.of(PAINT, d("3")));
        assertEquals(d("100.00"), r.subtotal());
        assertEquals(d("15.00"), r.vat());
    }

    @Test void aLineAlreadyCreditedInFullCannotBeCreditedAgain() {
        String m = refusal(Map.of(PAINT, d("4")), new Pick(PAINT, d("1")));
        assertEquals("\"Paint\" has already been credited in full", m);
    }

    @Test void askingForMoreThanIsLeftSaysHowMuchIs() {
        String m = refusal(Map.of(PAINT, d("3")), new Pick(PAINT, d("2")));
        assertTrue(m.contains("invoiced for 4") && m.contains("3 is already credited") && m.contains("at most 1 more"), m);
    }

    @Test void otherLinesAreNotAffected() {
        assertNull(refusal(Map.of(PAINT, d("4")), new Pick(LABOUR, d("2"))));
    }

    @Test void withNothingCreditedItBehavesAsBefore() {
        assertNull(refusal(Map.of(), new Pick(PAINT, d("4"))));
        assertNull(refusal(null, new Pick(PAINT, d("4"))));
        assertEquals(CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("2")))).subtotal(),
                CreditNoteLineRules.fromLines(LINES, List.of(new Pick(PAINT, d("2"))), Map.of()).subtotal());
    }

    @Test void remainingNeverGoesBelowZero() {
        assertEquals(d("1"), CreditNoteLineRules.remaining(d("4"), d("3")));
        assertEquals(d("0"), CreditNoteLineRules.remaining(d("4"), d("5")));
        assertEquals(d("4"), CreditNoteLineRules.remaining(d("4"), null));
    }

    @Test void theServiceChecksBeforeTakingANumberAndRecordsAfterSaving() throws Exception {
        String s = read("java/za/co/handyflow/platform/invoicing/application/internal/CreditNoteService.java");
        int lock = s.indexOf("lockInvoice(tenantId, invoiceId)"), check = s.indexOf("creditedByLine(tenantId, invoiceId));"), number = s.indexOf("numberGenerator.next(tenantId)"),
                save = s.indexOf("creditNoteRepo.save(creditNote);"), record = s.indexOf("recordLines(tenantId, creditNote.getId()");
        assertTrue(lock > 0 && lock < check && check < number && number < save && save < record);
        assertTrue(s.contains("FOR UPDATE") && s.contains("c.status <> 'REJECTED'"), "rejected credit notes give the quantity back");
        assertTrue(s.contains("WHERE l.tenant_id = ? AND l.invoice_id = ?"));
    }

    @Test void theMigrationKeepsOneRowPerCreditNoteLine() throws Exception {
        String m = read("resources/db/migration/V998__credit_note_lines.sql");
        assertTrue(m.contains("UNIQUE (credit_note_id, line_item_id)") && m.contains("CHECK (quantity > 0)"));
    }

    @Test void theListOfLinesNeedsInvoiceRead() throws Exception {
        String c = read("java/za/co/handyflow/platform/invoicing/api/CreditNoteController.java");
        int a = c.indexOf("@GetMapping(\"/invoices/{invoiceId}/credit-lines\")");
        assertTrue(a > 0 && c.substring(a, a + 120).contains("hasAuthority('INVOICE_READ')"));
    }
}
