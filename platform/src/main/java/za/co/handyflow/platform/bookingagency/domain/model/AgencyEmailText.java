package za.co.handyflow.platform.bookingagency.domain.model;

import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The wording of the emails this module sends. Pure, so the words can be tested. Every value that came from a person is escaped,
 * so a name like {@code <b>x</b>} shows as text. Booking emails speak for the client's business, not for the agency (decision D2).
 */
public final class AgencyEmailText {

    private AgencyEmailText() {}

    public record Mail(String subject, String html, String text) {}

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy 'at' HH:mm", Locale.ENGLISH);

    public enum Kind { CONFIRMED, RESCHEDULED, CANCELLED }

    public static Mail booking(Kind kind, String businessName, String businessPhone, String customerName, String service,
                               String withWhom, LocalDateTime start, String bookingNumber, String cancelReason, boolean calendarAttached) {
        return booking(kind, businessName, businessPhone, customerName, service, withWhom, start, bookingNumber, cancelReason, calendarAttached, null);
    }

    /** As above. With {@code manageUrl} (not for a cancelled booking) the email carries the customer's private link to move or cancel the booking. */
    public static Mail booking(Kind kind, String businessName, String businessPhone, String customerName, String service,
                               String withWhom, LocalDateTime start, String bookingNumber, String cancelReason, boolean calendarAttached, String manageUrl) {
        String link = kind == Kind.CANCELLED ? null : manageUrl;
        String when = start.format(WHEN);
        String hi = "Hi " + firstName(customerName) + ",";
        String subject, line;
        switch (kind) {
            case RESCHEDULED -> { subject = "Your booking at " + businessName + " has moved"; line = "Your booking has been moved to a new time."; }
            case CANCELLED -> { subject = "Your booking at " + businessName + " is cancelled"; line = "Your booking has been cancelled."; }
            default -> { subject = "Your booking at " + businessName + " is confirmed"; line = "Your booking is confirmed."; }
        }
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append("\n\n");
        t.append("What: ").append(service).append('\n');
        if (has(withWhom)) t.append("With: ").append(withWhom).append('\n');
        t.append(kind == Kind.CANCELLED ? "Was: " : "When: ").append(when).append('\n');
        t.append("Reference: ").append(bookingNumber).append('\n');
        if (kind == Kind.CANCELLED && has(cancelReason)) t.append("Reason: ").append(cancelReason).append('\n');
        if (has(link)) t.append("\nTo move or cancel your booking, open this link:\n").append(link).append('\n').append(has(businessPhone) ? "Or call " + businessPhone + ".\n" : "");
        else if (has(businessPhone)) t.append("\nTo change or cancel, call ").append(businessPhone).append(".\n");
        else t.append("\nTo change or cancel, reply to this email.\n");
        if (calendarAttached && kind != Kind.CANCELLED) t.append("\nOpen the attached file to add it to your calendar.\n");
        t.append("\n").append(businessName);

        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p>");
        h.append("<table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "What", service);
        if (has(withWhom)) row(h, "With", withWhom);
        row(h, kind == Kind.CANCELLED ? "Was" : "When", when);
        row(h, "Reference", bookingNumber);
        if (kind == Kind.CANCELLED && has(cancelReason)) row(h, "Reason", cancelReason);
        h.append("</table>");
        if (has(link)) h.append(linkParagraph(link, businessPhone));
        else h.append("<p>").append(has(businessPhone) ? "To change or cancel, call " + esc(businessPhone) + "." : "To change or cancel, reply to this email.").append("</p>");
        if (calendarAttached && kind != Kind.CANCELLED) h.append("<p>Open the attached file to add it to your calendar.</p>");
        h.append("<p>").append(esc(businessName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    public static Mail invoice(String agencyName, String agencyEmail, String clientName, String contactName, String number,
                               BigDecimal total, LocalDate due, boolean pdfAttached, String bankLine) {
        String subject = "Invoice " + number + " from " + agencyName;
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        StringBuilder t = new StringBuilder(hi).append("\n\n");
        t.append("Please find invoice ").append(number).append(" for ").append(DocumentFormat.money(total)).append(", due ").append(DocumentFormat.date(due)).append(".\n");
        if (pdfAttached) t.append("The invoice is attached as a PDF.\n");
        if (has(bankLine)) t.append("\nPay to: ").append(bankLine).append("\nUse ").append(number).append(" as the payment reference.\n");
        if (has(agencyEmail)) t.append("\nQuestions? Reply to this email or write to ").append(agencyEmail).append(".\n");
        t.append("\n").append(agencyName);

        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p>");
        h.append("<p>Please find invoice <b>").append(esc(number)).append("</b> for <b>").append(esc(DocumentFormat.money(total)))
                .append("</b>, due ").append(esc(DocumentFormat.date(due))).append(".</p>");
        if (pdfAttached) h.append("<p>The invoice is attached as a PDF.</p>");
        if (has(bankLine)) h.append("<p>Pay to: ").append(esc(bankLine)).append("<br>Use ").append(esc(number)).append(" as the payment reference.</p>");
        if (has(agencyEmail)) h.append("<p>Questions? Reply to this email or write to ").append(esc(agencyEmail)).append(".</p>");
        h.append("<p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** Sends a credit note to the client's contact. */
    public static Mail creditNote(String agencyName, String agencyEmail, String clientName, String contactName, String creditNumber, String invoiceNumber,
                                  BigDecimal total, boolean pdfAttached) {
        String subject = "Credit note " + creditNumber + " from " + agencyName;
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String line = "We have issued credit note " + creditNumber + " for " + DocumentFormat.money(total) + " against invoice " + invoiceNumber + ". It lowers what you owe on that invoice.";
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append('\n');
        if (pdfAttached) t.append("The credit note is attached as a PDF.\n");
        if (has(agencyEmail)) t.append("\nQuestions? Reply to this email or write to ").append(agencyEmail).append(".\n");
        t.append("\n").append(agencyName);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p>");
        if (pdfAttached) h.append("<p>The credit note is attached as a PDF.</p>");
        if (has(agencyEmail)) h.append("<p>Questions? Reply to this email or write to ").append(esc(agencyEmail)).append(".</p>");
        h.append("<p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** Tells the agency that a client asked to cancel or move a booking. */
    public static Mail changeRequest(String clientName, String customerName, String service, LocalDateTime start, String bookingNumber, boolean cancel, String note, String requestedBy) {
        String what = cancel ? "cancel" : "move";
        String subject = clientName + " asked to " + what + " a booking, " + start.format(SHORT_WHEN);
        String line = (has(requestedBy) ? requestedBy : clientName) + " (" + clientName + ") asked to " + what + " the booking for " + (has(customerName) ? customerName : "a customer") + ".";
        String ask = "Nothing has changed yet. Open the booking in HandyFlow to " + (cancel ? "cancel it" : "move it") + " or to leave it as it is.";
        StringBuilder t = new StringBuilder(line).append("\n\n");
        t.append("What: ").append(service).append('\n').append("When: ").append(start.format(WHEN)).append('\n').append("Reference: ").append(bookingNumber).append('\n');
        if (has(note)) t.append(cancel ? "Message: " : "They would like: ").append(note).append('\n');
        t.append('\n').append(ask);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(line)).append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "What", service);
        row(h, "When", start.format(WHEN));
        row(h, "Reference", bookingNumber);
        if (has(note)) row(h, cancel ? "Message" : "They would like", note);
        h.append("</table><p>").append(esc(ask)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    private static final DateTimeFormatter SHORT_WHEN = DateTimeFormatter.ofPattern("EEE d MMM 'at' HH:mm", Locale.ENGLISH);

    /** The reminder a customer gets before a booking. Speaks for the client's business, like the confirmation (decision D2). */
    public static Mail bookingReminder(String businessName, String businessPhone, String customerName, String service, String withWhom,
                                       LocalDateTime start, String bookingNumber) {
        return bookingReminder(businessName, businessPhone, customerName, service, withWhom, start, bookingNumber, null);
    }

    /** As above, with the customer's private link to move or cancel when {@code manageUrl} is given. */
    public static Mail bookingReminder(String businessName, String businessPhone, String customerName, String service, String withWhom,
                                       LocalDateTime start, String bookingNumber, String manageUrl) {
        String when = start.format(WHEN);
        String hi = "Hi " + firstName(customerName) + ",";
        String subject = "Reminder: your booking at " + businessName + ", " + start.format(SHORT_WHEN);
        String line = "This is a reminder of your booking.";
        String change = has(businessPhone) ? "Need to change or cancel? Please call " + businessPhone + "." : "Need to change or cancel? Please reply to this email.";
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append("\n\n");
        t.append("What: ").append(service).append('\n');
        if (has(withWhom)) t.append("With: ").append(withWhom).append('\n');
        t.append("When: ").append(when).append('\n');
        t.append("Reference: ").append(bookingNumber).append("\n\n").append(has(manageUrl) ? "Need to move or cancel? Open this link:\n" + manageUrl + (has(businessPhone) ? "\nOr call " + businessPhone + "." : "") : change).append("\n\n").append(businessName);

        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "What", service);
        if (has(withWhom)) row(h, "With", withWhom);
        row(h, "When", when);
        row(h, "Reference", bookingNumber);
        h.append("</table>").append(has(manageUrl) ? linkParagraph(manageUrl, businessPhone) : "<p>" + esc(change) + "</p>").append("<p>").append(esc(businessName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    private static String linkParagraph(String url, String businessPhone) {
        return "<p>Need to move or cancel your booking? <a href=\"" + esc(url) + "\">Manage your booking</a>."
                + (has(businessPhone) ? " Or call " + esc(businessPhone) + "." : "") + "</p>";
    }

    /** Tells the client's contact that a customer moved or cancelled their own booking from the link in their email. */
    public static Mail customerChange(String agencyName, String clientName, String contactName, String customerName, String service, LocalDateTime start,
                                      String bookingNumber, boolean cancelled, LocalDateTime was, String note) {
        String who = has(customerName) ? customerName : "A customer";
        String subject = who + (cancelled ? " cancelled" : " moved") + " a booking, " + start.format(SHORT_WHEN);
        String hi = "Hi " + firstName(contactName) + ",";
        String line = who + (cancelled ? " cancelled their booking" : " moved their booking") + " using the link in their email.";
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append("\n\n");
        t.append("What: ").append(service).append('\n');
        t.append(cancelled ? "Was: " : "Now: ").append(start.format(WHEN)).append('\n');
        if (!cancelled && was != null) t.append("Was: ").append(was.format(WHEN)).append('\n');
        t.append("Reference: ").append(bookingNumber).append('\n');
        if (has(note)) t.append("Reason: ").append(note).append('\n');
        t.append("\nNothing more for you to do. The time is free again in the diary.\n\n").append(agencyName);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "What", service);
        row(h, cancelled ? "Was" : "Now", start.format(WHEN));
        if (!cancelled && was != null) row(h, "Was", was.format(WHEN));
        row(h, "Reference", bookingNumber);
        if (has(note)) row(h, "Reason", note);
        h.append("</table><p>Nothing more for you to do. The time is free again in the diary.</p><p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /**
     * The reminder a client gets about an unpaid invoice. Stage 1 is friendly, 2 a second reminder, 3 the last one. Always polite.
     * Speaks for the agency.
     */
    public static Mail invoiceReminder(int stage, String agencyName, String agencyEmail, String clientName, String contactName, String number,
                                       BigDecimal balance, LocalDate due, long daysOverdue, boolean pdfAttached, String bankLine) {
        String subject = (stage >= 3 ? "Final reminder: invoice " : stage == 2 ? "Second reminder: invoice " : "Reminder: invoice ") + number + " from " + agencyName;
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String opening = stage >= 3 ? "This is our last reminder that invoice " + number + " is still unpaid."
                : stage == 2 ? "We are following up on invoice " + number + ", which is still unpaid."
                : "A friendly reminder that invoice " + number + " has not been paid yet.";
        String owing = "Amount outstanding: " + DocumentFormat.money(balance) + ". It was due on " + DocumentFormat.date(due)
                + (daysOverdue > 0 ? " (" + daysOverdue + " day" + (daysOverdue == 1 ? "" : "s") + " ago)." : ".");
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(opening).append('\n').append(owing).append('\n');
        if (pdfAttached) t.append("The invoice is attached again as a PDF.\n");
        if (has(bankLine)) t.append("\nPay to: ").append(bankLine).append("\nUse ").append(number).append(" as the payment reference.\n");
        t.append("\nIf you have already paid, please ignore this message and accept our thanks.");
        if (has(agencyEmail)) t.append(" Questions? Write to ").append(agencyEmail).append('.');
        t.append("\n\n").append(agencyName);

        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(opening)).append("<br>").append(esc(owing)).append("</p>");
        if (pdfAttached) h.append("<p>The invoice is attached again as a PDF.</p>");
        if (has(bankLine)) h.append("<p>Pay to: ").append(esc(bankLine)).append("<br>Use ").append(esc(number)).append(" as the payment reference.</p>");
        h.append("<p>If you have already paid, please ignore this message and accept our thanks.");
        if (has(agencyEmail)) h.append(" Questions? Write to ").append(esc(agencyEmail)).append('.');
        h.append("</p><p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** The email that carries a client's statement. Polite; says how much is owed and how many invoices are late. */
    public static Mail statement(String agencyName, String agencyEmail, String clientName, String contactName, BigDecimal owing, LocalDate asOf,
                                 long overdueCount, boolean pdfAttached, String bankLine) {
        String subject = "Statement from " + agencyName + " as at " + DocumentFormat.date(asOf);
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String line = "Here is your statement as at " + DocumentFormat.date(asOf) + ". The amount outstanding is " + DocumentFormat.money(owing) + "."
                + (overdueCount > 0 ? " " + overdueCount + (overdueCount == 1 ? " invoice is" : " invoices are") + " past the due date." : "");
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append('\n');
        if (pdfAttached) t.append("The statement is attached as a PDF.\n");
        if (has(bankLine)) t.append("\nPay to: ").append(bankLine).append("\nUse the invoice number as the payment reference.\n");
        t.append("\nIf you have already paid, please ignore this message and accept our thanks.");
        if (has(agencyEmail)) t.append(" Questions? Write to ").append(agencyEmail).append('.');
        t.append("\n\n").append(agencyName);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p>");
        if (pdfAttached) h.append("<p>The statement is attached as a PDF.</p>");
        if (has(bankLine)) h.append("<p>Pay to: ").append(esc(bankLine)).append("<br>Use the invoice number as the payment reference.</p>");
        h.append("<p>If you have already paid, please ignore this message and accept our thanks.");
        if (has(agencyEmail)) h.append(" Questions? Write to ").append(esc(agencyEmail)).append('.');
        h.append("</p><p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** Tells the client's contact that a booking is waiting for them to approve. Sent in the agency's name. */
    public static Mail approvalRequest(String agencyName, String clientName, String contactName, String customerName, String service, LocalDateTime start, String bookingNumber) {
        String subject = "A booking is waiting for your approval, " + start.format(SHORT_WHEN);
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String line = "We have taken a booking for " + (has(customerName) ? customerName : "a customer") + " that needs your approval before it is confirmed.";
        String ask = "Please sign in to your client portal and approve or decline it. The customer hears nothing until you do.";
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append("\n\n");
        t.append("What: ").append(service).append('\n').append("When: ").append(start.format(WHEN)).append('\n').append("Reference: ").append(bookingNumber).append("\n\n").append(ask).append("\n\n").append(agencyName);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "What", service);
        row(h, "When", start.format(WHEN));
        row(h, "Reference", bookingNumber);
        h.append("</table><p>").append(esc(ask)).append("</p><p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** The same request again, for a booking the client has not answered. */
    public static Mail approvalNudge(String agencyName, String clientName, String contactName, String customerName, String service, LocalDateTime start, String bookingNumber) {
        Mail m = approvalRequest(agencyName, clientName, contactName, customerName, service, start, bookingNumber);
        String intro = "A reminder: this booking is still waiting for you, and the customer has not been told anything yet.";
        String subject = "Reminder: a booking is still waiting for your approval, " + start.format(SHORT_WHEN);
        String text = m.text().replaceFirst("\n\n", "\n\n" + java.util.regex.Matcher.quoteReplacement(intro) + "\n\n");
        String html = m.html().replaceFirst("</p>", "</p><p><b>" + esc(intro) + "</b></p>");
        return new Mail(subject, html, text);
    }

    /**
     * A message taken for the client by the agency: who called, how to reach them, and what they said. Sent in the agency's name to the client's
     * contact. {@code nudgeNumber} 0 is the first email; 1 and up are reminders that it has not been opened in the portal.
     */
    public static Mail message(String agencyName, String clientName, String contactName, String callerName, String phone, String email,
                               String body, boolean urgent, java.time.LocalDateTime takenAt, int nudgeNumber) {
        String who = has(callerName) ? callerName.trim() : "A caller";
        String subject = (urgent ? "URGENT: " : "") + (nudgeNumber > 0 ? "Reminder: " : "") + "Message from " + who;
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String intro = nudgeNumber > 0
                ? "This message is still marked unread. Please open your client portal to read it, or reply to the caller."
                : "We took this message for you" + (urgent ? ". The caller marked it urgent." : ".");
        StringBuilder t = new StringBuilder(hi).append("\n\n").append(intro).append("\n\n");
        t.append("From: ").append(who).append('\n');
        if (has(phone)) t.append("Phone: ").append(phone.trim()).append('\n');
        if (has(email)) t.append("Email: ").append(email.trim()).append('\n');
        t.append("Taken: ").append(takenAt.format(WHEN)).append("\n\n").append(body.trim()).append("\n\n");
        t.append("You can also see it, and mark it read, in your client portal.\n\n").append(agencyName);
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\">");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(urgent ? "<b>" : "").append(esc(intro)).append(urgent ? "</b>" : "").append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        row(h, "From", who);
        if (has(phone)) row(h, "Phone", phone.trim());
        if (has(email)) row(h, "Email", email.trim());
        row(h, "Taken", takenAt.format(WHEN));
        h.append("</table><p style=\"white-space:pre-wrap;border-left:3px solid #d1d5db;padding-left:12px\">").append(esc(body.trim())).append("</p>");
        h.append("<p>You can also see it, and mark it read, in your client portal.</p><p>").append(esc(agencyName)).append("</p></div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    /** Asks the client's contact to read and approve the rulebook the agents will follow for them. */
    public static Mail rulebookRequest(String agencyName, String clientName, String contactName, int version) {
        String subject = "Please approve how we answer for " + clientName;
        String hi = "Hi " + (has(contactName) ? firstName(contactName) : clientName) + ",";
        String intro = "We have written down how our team answers the phone and handles bookings for " + clientName + " (rulebook version " + version
                + "). Please read it in your client portal and approve it, or tell us what to change. Our team follows it only once you have approved it.";
        String t = hi + "\n\n" + intro + "\n\n" + agencyName;
        String h = "<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\"><p>" + esc(hi) + "</p><p>" + esc(intro) + "</p><p>" + esc(agencyName) + "</p></div>";
        return new Mail(subject, h, t);
    }

    /** Tells the agency what the client decided about a rulebook version. */
    public static Mail rulebookDecision(String clientName, int version, boolean approved, String decidedBy, String comment) {
        String subject = clientName + (approved ? " approved rulebook version " : " asked for changes to rulebook version ") + version;
        StringBuilder t = new StringBuilder(subject).append('.');
        if (has(decidedBy)) t.append("\nBy: ").append(decidedBy.trim());
        if (has(comment)) t.append("\n\n").append(comment.trim());
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\"><p>").append(esc(subject)).append(".</p>");
        if (has(decidedBy)) h.append("<p>By: ").append(esc(decidedBy.trim())).append("</p>");
        if (has(comment)) h.append("<p style=\"white-space:pre-wrap;border-left:3px solid #d1d5db;padding-left:12px\">").append(esc(comment.trim())).append("</p>");
        h.append("</div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    private static void row(StringBuilder h, String k, String v) {
        h.append("<tr><td style=\"padding:3px 16px 3px 0;color:#6b7280\">").append(esc(k)).append("</td><td style=\"padding:3px 0\"><b>").append(esc(v)).append("</b></td></tr>");
    }

    static String firstName(String full) {
        if (full == null || full.isBlank()) return "there";
        return full.trim().split("\\s+")[0];
    }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
