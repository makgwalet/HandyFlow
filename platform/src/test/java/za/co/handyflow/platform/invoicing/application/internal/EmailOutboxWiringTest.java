package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks that customer email goes through the outbox. Run from the platform folder. */
class EmailOutboxWiringTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/invoicing");

    private static String read(String relative) throws IOException { return Files.readString(MAIN.resolve(relative)); }

    @Test void theMailerQueuesInsteadOfSendingInTheBackground() throws IOException {
        String m = read("application/internal/CustomerMailer.java");
        assertTrue(m.contains("outbox.enqueue(tenantId, ref, o.get())"));
        assertFalse(m.contains("emailService.sendMessage(") , "no fire-and-forget send is left");
        assertTrue(m.contains("emailService.sendMessageNow(o)"), "a person waiting still gets a synchronous send");
        assertTrue(m.contains("outbox.recordDirect("));
    }

    @Test void queuingJoinsTheCallersTransactionAndSendingLocksRows() throws IOException {
        String s = read("application/internal/EmailOutboxService.java");
        int enqueue = s.indexOf("public boolean enqueue(");
        assertTrue(s.lastIndexOf("@Transactional", enqueue) > s.lastIndexOf("}", enqueue - 1) - 400, "enqueue is transactional");
        assertTrue(s.contains("FOR UPDATE SKIP LOCKED"));
        assertTrue(s.contains("DELETE FROM inv_email_outbox_files WHERE outbox_id = ?"), "documents are not kept once sent");
    }

    @Test void theSweepRunsUnderTheSchedulerLease() throws IOException {
        String s = read("application/internal/EmailOutboxScheduler.java");
        assertTrue(s.contains("lease.runExclusively(\"invoicing-email-outbox\""));
        assertTrue(s.contains("outbox.processDue()"));
    }

    @Test void everyCustomerEmailCallNamesItsDocument() throws IOException {
        for (String f : new String[] {"InvoicingScheduler", "InvoiceService", "InvoiceComposeService", "CreditNoteService", "QuoteService"}) {
            String src = read("application/internal/" + f + ".java");
            for (String line : src.split("\n")) {
                if (line.contains("mailer.send(") || line.contains("mailer.sendNow(")) assertTrue(line.contains("DocRef."), f + ": " + line.trim());
            }
        }
    }

    @Test void theEndpointsAreGuarded() throws IOException {
        String c = read("api/EmailOutboxController.java");
        assertTrue(c.contains("hasAuthority('INVOICE_READ')"));
        assertTrue(c.indexOf("hasAuthority('INVOICE_SEND')") > c.indexOf("/emails/{id}/retry"));
    }

    @Test void theMigrationKeepsNoContentForSentMail() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V989__invoice_email_outbox.sql"));
        assertTrue(sql.contains("'PENDING','SENT','FAILED','ERROR'"));
        assertTrue(sql.contains("ON DELETE CASCADE"));
    }
}
