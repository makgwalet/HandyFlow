package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Every email a company sends its customer goes through the branded mailer, not the HandyFlow-branded templates. */
class CustomerEmailWiringTest {

    private static final String M = "src/main/java/za/co/handyflow/platform/";
    private static String read(String p) throws IOException { return Files.readString(Path.of(M + p)); }

    @Test void noInvoicingEmailUsesTheHandyFlowTemplatesOrASupplierPlaceholder() throws IOException {
        for (String f : new String[]{"InvoiceComposeService", "InvoicingScheduler", "CreditNoteService", "InvoiceService", "QuoteService"}) {
            String s = read("invoicing/application/internal/" + f + ".java");
            assertFalse(s.contains("EmailTemplates."), f + " still uses EmailTemplates");
            assertFalse(s.contains("\"Your supplier\""), f + " still sends 'Your supplier'");
            assertFalse(s.contains("emailService.send"), f + " still sends directly");
            assertTrue(s.contains("mailer."), f + " does not use the mailer");
        }
    }

    @Test void theMailerSetsTheSenderNameReplyToAndPlainText() throws IOException {
        String m = read("invoicing/application/internal/CustomerMailer.java");
        assertTrue(m.contains("SenderIdentity.displayName(t.companyName(), \"HandyFlow\")"));
        assertTrue(m.contains("SenderIdentity.replyTo(t.billingEmail(), t.email())"));
        assertTrue(m.contains("CustomerEmail.text(brand, content)"));
        assertTrue(m.contains("SenderIdentity.subject(subject)"));
        assertTrue(m.contains("signatures.renderSignatureHtml(tenantId)"));
        String e = read("shared/EmailService.java");
        assertTrue(e.contains("helper.setReplyTo(o.replyTo())"));
        assertTrue(e.contains("helper.setText(o.text(), o.html())"));
        assertTrue(e.contains("helper.addInline("));
    }

    @Test void theQuoteLinkAndPaymentStillReachTheCustomer() throws IOException {
        String q = read("invoicing/application/internal/QuoteService.java");
        assertTrue(q.contains("InvoiceEmails.quoteSent(") && q.contains("InvoiceEmails.quoteExpiring(") && q.contains("InvoiceEmails.invoiceFromQuote("));
        assertTrue(q.contains("frontendUrl + \"/q/\" + quote.getPublicAccessToken()"));
        assertTrue(read("invoicing/application/internal/InvoiceService.java").contains("InvoiceEmails.paymentReceipt("));
    }
}
