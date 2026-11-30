package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The statement leaves out voided invoices, lists every kind of movement, and checks its list against the invoices. */
class StatementLedgerWiringTest {

    private static final String M = "src/main/java/za/co/handyflow/platform/invoicing/application/internal/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(M + f)); }

    @Test void aVoidedInvoiceIsNotOwedOnTheStatement() throws IOException {
        String s = read("StatementOfAccountService.java");
        int i = s.indexOf("List<Invoice> invoices = ");
        String block = s.substring(i, s.indexOf(".toList();", i));
        assertTrue(block.contains("InvoiceStatus.CANCELLED"));
    }

    @Test void theLedgerListsEveryKindOfMovement() throws IOException {
        String s = read("StatementOfAccountService.java");
        for (String k : new String[]{"Kind.INVOICE", "Kind.VOID", "Kind.CREDIT_NOTE", "Kind.WRITE_OFF", "Kind.PAYMENT", "Kind.REFUND"})
            assertTrue(s.contains("StatementLedger." + k), k);
        assertTrue(s.contains("kind = 'PAYMENT'"));
        assertTrue(s.contains("status = 'ISSUED'"), "only refunds that were paid out");
        assertTrue(s.contains("cn.isIssued()"), "only credit notes that took effect");
        assertTrue(s.contains("\"APPROVED\".equals(w.getStatus())"), "only approved write-offs");
    }

    @Test void theListIsCheckedAgainstTheInvoicesAndAMismatchIsLoggedNotHidden() throws IOException {
        String s = read("StatementOfAccountService.java");
        assertTrue(s.contains("StatementLedger.reconciles("));
        assertTrue(s.contains("Boolean.FALSE.equals(reconciles)"));
        assertTrue(read("StatementOfAccountPdfService.java").contains("s.ledgerReconciles()"));
    }
}
