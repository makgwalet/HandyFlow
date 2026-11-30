package za.co.handyflow.platform.invoicing.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Turns the scattered records about an invoice into one dated list, newest first. Pure. */
public final class InvoiceActivityRules {
    private InvoiceActivityRules() {}

    public static final String GOOD = "good", BAD = "bad", WARN = "warn", INFO = "info";

    public record Event(Instant at, String kind, String title, String detail, BigDecimal amount, String tone) {}

    public static Event created(Instant at)  { return at == null ? null : new Event(at, "CREATED", "Created", null, null, INFO); }
    public static Event issued(Instant at)   { return at == null ? null : new Event(at, "ISSUED", "Issued to the customer", null, null, INFO); }
    public static Event paidInFull(Instant at) { return at == null ? null : new Event(at, "PAID", "Paid in full", null, null, GOOD); }
    public static Event voided(Instant at)   { return at == null ? null : new Event(at, "VOIDED", "Cancelled", null, null, BAD); }

    /** An email about the invoice; a failed one reads as a warning with the reason. */
    public static Event email(Instant at, String status, String toEmail, String subject, String error) {
        if (at == null) return null;
        String s = status == null ? "" : status;
        return switch (s) {
            case "SENT" -> new Event(at, "EMAIL", "Emailed to " + toEmail, subject, null, INFO);
            case "FAILED", "ERROR" -> new Event(at, "EMAIL_FAILED", "Email to " + toEmail + " could not be sent",
                    blank(error) ? subject : error, null, WARN);
            default -> new Event(at, "EMAIL_QUEUED", "Email to " + toEmail + " waiting to go", subject, null, INFO);
        };
    }

    public static Event payment(Instant at, BigDecimal amount, String receiptNumber, String method) {
        if (at == null) return null;
        String how = blank(method) ? null : method.replace('_', ' ').toLowerCase();
        return new Event(at, "PAYMENT", "Payment received", join(receiptNumber, how), amount, GOOD);
    }

    public static Event creditNote(Instant at, String status, String number, BigDecimal total, String reason) {
        if (at == null) return null;
        if ("REJECTED".equals(status)) return new Event(at, "CREDIT_NOTE", "Credit note " + number + " rejected", reason, total, WARN);
        if ("PENDING_APPROVAL".equals(status)) return new Event(at, "CREDIT_NOTE", "Credit note " + number + " waiting for approval", reason, total, WARN);
        return new Event(at, "CREDIT_NOTE", "Credit note " + number, reason, total, INFO);
    }

    public static Event writeOff(Instant at, String status, BigDecimal amount, String reason) {
        if (at == null) return null;
        return switch (status == null ? "" : status) {
            case "REQUESTED" -> new Event(at, "WRITE_OFF", "Write-off requested", reason, amount, WARN);
            case "APPROVED"  -> new Event(at, "WRITE_OFF", "Written off as bad debt", reason, amount, BAD);
            case "REJECTED"  -> new Event(at, "WRITE_OFF", "Write-off declined", reason, amount, INFO);
            case "REVERSED"  -> new Event(at, "WRITE_OFF", "Write-off reversed", reason, amount, INFO);
            default -> null;
        };
    }

    /** Everything in one list, newest first; nulls dropped. Events at the same moment keep the order they were given in. */
    @SafeVarargs
    public static List<Event> merge(List<Event>... groups) {
        List<Event> all = new ArrayList<>();
        for (List<Event> g : groups) if (g != null) for (Event e : g) if (e != null) all.add(e);
        all.sort(Comparator.comparing(Event::at).reversed());
        return all;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String join(String a, String b) {
        if (blank(a)) return blank(b) ? null : b;
        return blank(b) ? a : a + " · " + b;
    }
}
