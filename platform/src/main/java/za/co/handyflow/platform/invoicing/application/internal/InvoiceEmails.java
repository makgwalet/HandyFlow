package za.co.handyflow.platform.invoicing.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Callout;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.util.ArrayList;
import java.util.List;

/** The wording of each email a company sends its customer about an invoice, quote or credit note. Pure; money arrives formatted. */
public final class InvoiceEmails {

    private InvoiceEmails() {}

    private static String hello(String clientName) {
        return clientName == null || clientName.isBlank() ? "Hello," : "Hi " + clientName.trim() + ",";
    }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    public static Content invoiceSent(String company, String clientName, String number, String amount, String dueText) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Invoice", number));
        facts.add(new Fact("Amount", amount));
        if (has(dueText)) facts.add(new Fact("Due", dueText));
        return new Content("Invoice " + number + " from " + company + " for " + amount, "Invoice " + number, hello(clientName),
                List.of("Please find your invoice from " + company + " attached as a PDF."), facts, null, null,
                "If anything looks wrong, reply to this email and " + company + " will get back to you.");
    }

    public static Content invoiceFromQuote(String company, String clientName, String number, String amount) {
        return new Content("Invoice " + number + " from " + company, "Invoice " + number, hello(clientName),
                List.of("Thank you for accepting the quote. Your invoice from " + company + " is attached as a PDF."),
                List.of(new Fact("Invoice", number), new Fact("Amount", amount)), null, null,
                "If anything looks wrong, reply to this email and " + company + " will get back to you.");
    }

    public static Content recurringInvoice(String company, String clientName, String number, String amount, String scheduleTitle) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Invoice", number));
        facts.add(new Fact("Amount", amount));
        if (has(scheduleTitle)) facts.add(new Fact("For", scheduleTitle));
        return new Content("Invoice " + number + " from " + company, "Invoice " + number, hello(clientName),
                List.of("Your regular invoice from " + company + " is attached as a PDF."), facts, null, null,
                "If anything looks wrong, reply to this email and " + company + " will get back to you.");
    }

    public static Content overdueReminder(String company, String clientName, String number, String balance, long daysOverdue, String urgencyLabel) {
        Tone tone = daysOverdue >= 30 ? Tone.URGENT : Tone.WARN;
        String callout = daysOverdue + (daysOverdue == 1 ? " day" : " days") + " overdue.";
        return new Content(urgencyLabel + ": invoice " + number + " is overdue", urgencyLabel + ": invoice " + number + " is overdue", hello(clientName),
                List.of("Our records show that invoice " + number + " from " + company + " has not been paid in full. A copy is attached.",
                        "If you have already paid, please ignore this message and accept our thanks."),
                List.of(new Fact("Invoice", number), new Fact("Still owing", balance)), new Callout(tone, callout), null,
                "If you cannot pay on time, reply to this email so that " + company + " can help.");
    }

    public static Content creditNote(String company, String clientName, String creditNoteNumber, String invoiceNumber, String amount, String reason) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Credit note", creditNoteNumber));
        facts.add(new Fact("Against invoice", invoiceNumber));
        facts.add(new Fact("Amount", amount));
        List<String> paras = new ArrayList<>();
        paras.add(company + " has issued a credit note against invoice " + invoiceNumber + ". It is attached as a PDF.");
        if (has(reason)) paras.add("Reason: " + reason.trim());
        return new Content("Credit note " + creditNoteNumber + " from " + company, "Credit note " + creditNoteNumber, hello(clientName), paras, facts, null, null, null);
    }

    public static Content quoteSent(String company, String clientName, String number, String amount, String url) {
        return new Content("Quote " + number + " from " + company + " for " + amount, "Quote " + number, hello(clientName),
                List.of(company + " has sent you a quote, attached as a PDF. You can look at it online and accept or decline it from the link below."),
                List.of(new Fact("Quote", number), new Fact("Total", amount)), null, new Button("View and respond to the quote", url),
                "If you have questions, reply to this email.");
    }

    public static Content quoteExpiring(String company, String clientName, String number, String amount, int daysLeft, String url) {
        String when = daysLeft <= 1 ? "tomorrow" : "in " + daysLeft + " days";
        return new Content("Quote " + number + " expires " + when, "Quote " + number + " expires " + when, hello(clientName),
                List.of("The quote from " + company + " is still waiting for your answer."),
                List.of(new Fact("Quote", number), new Fact("Total", amount)), new Callout(Tone.WARN, "It expires " + when + "."),
                new Button("View and respond to the quote", url), "If you have questions, reply to this email.");
    }

    public static Content paymentReceipt(String company, String clientName, String number, String paidNow, String totalPaid, String invoiceTotal,
                                         String balance, boolean settled, String method, String reference) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Invoice", number));
        facts.add(new Fact("Received now", paidNow));
        if (has(method)) facts.add(new Fact("Method", method.trim()));
        if (has(reference)) facts.add(new Fact("Reference", reference.trim()));
        facts.add(new Fact("Invoice total", invoiceTotal));
        facts.add(new Fact("Paid to date", totalPaid));
        if (!settled) facts.add(new Fact("Still owing", balance));
        return new Content("Payment of " + paidNow + " received", "Payment received", hello(clientName),
                List.of("Thank you. " + company + " has received your payment. A receipt is attached as a PDF."), facts,
                settled ? new Callout(Tone.OK, "Invoice " + number + " is paid in full.") : null, null, null);
    }

    public static Content statement(String company, String clientName, String asAt, String balance) {
        return new Content("Statement of account from " + company, "Statement of account", hello(clientName),
                List.of(company + " has sent you your statement of account as at " + asAt + ". It is attached as a PDF.",
                        "If you have already paid, please ignore the amount below and accept our thanks."),
                List.of(new Fact("As at", asAt), new Fact("Balance owing", balance)), null, null,
                "If anything looks wrong, reply to this email and " + company + " will get back to you.");
    }
}
