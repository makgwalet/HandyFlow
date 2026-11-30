package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceEmailsTest {

    private static final Brand B = new Brand("Acme", "#1B3A6B", null, "", null, "");
    private static String text(Content c) { return CustomerEmail.text(B, c); }

    @Test void theInvoiceEmailNamesTheCompanyAndNeverYourSupplier() {
        String t = text(InvoiceEmails.invoiceSent("Acme", "Sam", "INV-1", "R 100.00", "30 November 2026"));
        assertTrue(t.contains("Hi Sam,") && t.contains("from Acme") && t.contains("Due: 30 November 2026"));
        assertFalse(t.contains("Your supplier"));
    }

    @Test void aMissingNameGivesAPlainHello() {
        assertTrue(text(InvoiceEmails.invoiceSent("Acme", null, "INV-1", "R 1", null)).contains("Hello,"));
        assertFalse(text(InvoiceEmails.invoiceSent("Acme", " ", "INV-1", "R 1", null)).contains("Due:"));
    }

    @Test void theOverdueReminderGetsMoreUrgentWithAge() {
        assertEquals(Tone.WARN, InvoiceEmails.overdueReminder("Acme", "Sam", "INV-1", "R 1", 7, "Reminder").callout().tone());
        assertEquals(Tone.URGENT, InvoiceEmails.overdueReminder("Acme", "Sam", "INV-1", "R 1", 45, "Final notice").callout().tone());
        assertTrue(text(InvoiceEmails.overdueReminder("Acme", "Sam", "INV-1", "R 1", 1, "Reminder")).contains("1 day overdue."));
        assertTrue(text(InvoiceEmails.overdueReminder("Acme", "Sam", "INV-1", "R 1", 7, "Reminder")).contains("from Acme"));
    }

    @Test void aCreditNoteEmailEscapesTheClientAndReasonInTheHtml() {
        Content c = InvoiceEmails.creditNote("Acme", "Sam <b>", "CN-1", "INV-1", "R 50.00", "Wrong <script>alert(1)</script> price");
        String h = CustomerEmail.html(B, c);
        assertFalse(h.contains("<script>alert"));
        assertFalse(h.contains("Sam <b>"));
        assertTrue(h.contains("Wrong &lt;script&gt;"));
    }

    @Test void aCreditNoteWithoutAReasonHasNoReasonLine() {
        assertFalse(text(InvoiceEmails.creditNote("Acme", "Sam", "CN-1", "INV-1", "R 50.00", " ")).contains("Reason:"));
    }

    @Test void theQuoteEmailsCarryTheResponseLink() {
        assertEquals("https://x.co/q/t", InvoiceEmails.quoteSent("Acme", "Sam", "QT-1", "R 1", "https://x.co/q/t").button().url());
        Content e = InvoiceEmails.quoteExpiring("Acme", "Sam", "QT-1", "R 1", 1, "https://x.co/q/t");
        assertTrue(e.heading().contains("tomorrow"));
        assertTrue(InvoiceEmails.quoteExpiring("Acme", "Sam", "QT-1", "R 1", 3, "https://x.co/q/t").heading().contains("in 3 days"));
    }

    @Test void theReceiptShowsWhatIsStillOwingOrThatItIsSettled() {
        String part = text(InvoiceEmails.paymentReceipt("Acme", "Sam", "INV-1", "R 40.00", "R 40.00", "R 100.00", "R 60.00", false, "EFT", "REF1"));
        assertTrue(part.contains("Still owing: R 60.00") && part.contains("Method: EFT") && part.contains("Reference: REF1"));
        assertFalse(part.contains("paid in full"));
        String full = text(InvoiceEmails.paymentReceipt("Acme", "Sam", "INV-1", "R 100.00", "R 100.00", "R 100.00", "R 0.00", true, null, null));
        assertTrue(full.contains("paid in full"));
        assertFalse(full.contains("Still owing"));
        assertFalse(full.contains("Method:"));
    }

    @Test void aRecurringInvoiceIsNotDescribedAsFromAQuote() {
        String r = text(InvoiceEmails.recurringInvoice("Acme", "Sam", "INV-2", "R 5.00", "Monthly site security"));
        assertTrue(r.contains("regular invoice") && r.contains("For: Monthly site security"));
        assertFalse(r.contains("quote"));
        assertTrue(text(InvoiceEmails.invoiceFromQuote("Acme", "Sam", "INV-3", "R 5.00")).contains("accepting the quote"));
    }
}
