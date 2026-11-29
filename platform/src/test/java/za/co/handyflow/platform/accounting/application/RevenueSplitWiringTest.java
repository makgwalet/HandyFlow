package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: invoice revenue goes to the income accounts by kind of sale, and a credit note reverses the same ones. */
class RevenueSplitWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }
    private static final String HANDLER = "accounting/application/internal/InvoicingAccountingEventHandler.java";

    private static String between(String s, String from, String to) {
        int a = s.indexOf(from); assertTrue(a >= 0, from);
        int b = s.indexOf(to, a); assertTrue(b > a, to);
        return s.substring(a, b);
    }

    @Test void theInvoiceJournalCreditsEachRevenueAccountAndKeepsTheOldWayWithoutTheSplitter() throws IOException {
        String body = between(read(HANDLER), "void onInvoiceIssued(", "void onInvoicePaymentRecorded(");
        assertTrue(body.contains("revenueSplitter.forInvoice(event.tenantId(), event.invoiceId(), event.subtotal(), revenueAccountId)"));
        assertTrue(body.contains(": Map.of(revenueAccountId, event.subtotal())"));
        assertTrue(body.contains("accountId, \"Revenue — \" + event.invoiceNumber(), null, amount)"));
    }

    @Test void theCreditNoteDebitsTheSameAccountsInTheSameProportions() throws IOException {
        String body = between(read(HANDLER), "void onCreditNoteIssued(", "private UUID findAccountByCode(");
        assertTrue(body.contains("revenueSplitter.forCreditNote(event.tenantId(), event.invoiceId(), event.subtotal(), revenueAccountId)"));
        assertTrue(body.contains("accountId, \"Revenue reversed — \" + ref, amount, null)"));
    }

    @Test void theSplitterNeverLosesAPostingItFallsBackToTheDefaultAccount() throws IOException {
        String s = read("accounting/application/internal/InvoiceRevenueSplitter.java");
        assertEquals(2, s.split("catch \\(RuntimeException e\\)", -1).length - 1);
        assertTrue(s.contains("active.getOrDefault(code, defaultAccountId)"), "a missing or switched-off income account falls back");
        assertTrue(s.contains("accounts.findAllActive(tenantId)"));
        assertTrue(s.contains("if (byCode.isEmpty()) return single(defaultAccountId, total);"));
    }

    @Test void accountingStillDependsOnlyOnInvoicingNotCatalogue() throws IOException {
        assertFalse(read("accounting/application/internal/InvoiceRevenueSplitter.java").contains("catalogue"));
        assertTrue(read("accounting/package-info.java").indexOf("catalogue") < 0);
    }

    @Test void invoicingReportsEachLinesKindOfItemWithoutBreakingItsConstructor() throws IOException {
        String impl = read("invoicing/application/internal/InvoicingFacadeImpl.java");
        assertTrue(impl.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    private za.co.handyflow.platform.catalogue.CatalogueFacade catalogueFacade;"));
        assertTrue(impl.contains("new RevenueLine(type == null || type.isEmpty() ? null : type, li.getLineTotal())"));
        assertTrue(read("invoicing/application/InvoicingFacade.java").contains("default List<RevenueLine> revenueLines("), "other implementers need not provide it");
    }
}
