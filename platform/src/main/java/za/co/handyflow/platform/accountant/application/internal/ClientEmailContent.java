package za.co.handyflow.platform.accountant.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Callout;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the practice's emails to its own clients say. Pure text: the mailer adds the firm's name, colour, logo and
 * signature. Money prints as R 12 500.00 and dates as 8 Dec 2026, not R12500.00 and 2026-12-08.
 */
public final class ClientEmailContent {
    private ClientEmailContent() {}

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    public static String money(BigDecimal v) {
        if (v == null) return "R 0.00";
        String s = v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        String[] p = s.split("\\.");
        String whole = p[0].startsWith("-") ? p[0].substring(1) : p[0];
        StringBuilder g = new StringBuilder();
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) g.append(' ');
            g.append(whole.charAt(i));
        }
        return (p[0].startsWith("-") ? "-R " : "R ") + g + "." + p[1];
    }

    public static String date(LocalDate d) { return d == null ? "" : DATE.format(d); }

    public static Content welcome(String clientName, String firmName) {
        return new Content("Your file has been set up", "Welcome to " + firmName, "Dear " + clientName + ",",
                List.of(firmName + " has set up your file. From here we will keep you posted on what we need from you and what is due to SARS.",
                        "Reply to this email if anything on your file needs correcting."),
                List.of(), null, null, null);
    }

    public static Content portalInvite(String clientName, String firmName, String acceptUrl) {
        return new Content("You are invited to your client portal", "Your client portal", "Dear " + clientName + ",",
                List.of(firmName + " has invited you to its client portal, where you can see your fee notes, send documents and follow your tax deadlines."),
                List.of(), new Callout(Tone.INFO, "This link works for 7 days. If you were not expecting it, ignore this email."),
                new Button("Set up your account", acceptUrl), null);
    }

    /**
     * Password reset for a portal user. {@code firmName} is the practice the person is a client of, or null when they
     * belong to several practices (then the email stays neutral rather than naming the wrong one).
     */
    public static Content passwordReset(String fullName, String firmName, String resetUrl, long minutes) {
        String who = fullName == null || fullName.isBlank() ? "there" : fullName.trim();
        String what = firmName == null ? "your client portal password" : "your " + firmName + " client portal password";
        return new Content("Reset your client portal password", "Reset your password", "Dear " + who + ",",
                List.of("We received a request to reset " + what + "."),
                List.of(), new Callout(Tone.INFO, "This link works for " + minutes + " minutes. If you did not ask for it, ignore this email. Your password has not been changed."),
                new Button("Choose a new password", resetUrl), null);
    }

    /** A friendly reminder that a fee note is past its due date. Stage 7, 30 or 60 sets how firm the wording is. */
    public static Content feeNoteOverdue(String clientName, String number, BigDecimal balance, LocalDate dueDate, long daysOverdue, int stage) {
        String lead = stage >= 60 ? "Our records show fee note " + number + " is now " + daysOverdue + " days past its due date."
                : stage >= 30 ? "Fee note " + number + " is " + daysOverdue + " days past its due date and is still unpaid."
                : "A reminder that fee note " + number + " was due on " + date(dueDate) + " and has not been paid yet.";
        return new Content("Payment reminder for " + number, "Payment reminder", "Dear " + clientName + ",",
                List.of(lead, "If you have already paid, thank you, and please ignore this email. If anything on the fee note is wrong, reply and tell us."),
                List.of(new Fact("Fee note", number), new Fact("Amount owing", money(balance)), new Fact("Was due", date(dueDate))),
                null, null, null);
    }

    /** The one practice to name in a portal email: only when every active access belongs to the same practice. */
    public static java.util.UUID singleFirm(java.util.Collection<java.util.UUID> tenantIds) {
        java.util.Set<java.util.UUID> distinct = new java.util.HashSet<>(tenantIds == null ? List.of() : tenantIds);
        distinct.remove(null);
        return distinct.size() == 1 ? distinct.iterator().next() : null;
    }

    /** {@code attached} is true only when the PDF really is on the email. */
    public static Content feeNote(String clientName, String number, String title, BigDecimal due, LocalDate dueDate, boolean attached) {
        List<String> paras = new ArrayList<>();
        paras.add(attached ? "Your " + title.toLowerCase(Locale.ENGLISH) + " is attached."
                : "Your " + title.toLowerCase(Locale.ENGLISH) + " is ready. Reply to this email and we will send you a copy.");
        return new Content(title + " " + number, title + " " + number, "Dear " + clientName + ",", paras,
                List.of(new Fact(title, number), new Fact("Amount due", money(due)), new Fact("Due date", date(dueDate))),
                null, null, "Please use " + number + " as your payment reference.");
    }

    public static Content paymentReceived(String clientName, String number, BigDecimal amount, LocalDate on) {
        return new Content("Payment received", "Payment received", "Dear " + clientName + ",",
                List.of("Thank you. We have received your payment and " + number + " is now paid in full."),
                List.of(new Fact("Fee note", number), new Fact("Amount received", money(amount)), new Fact("Date", date(on))),
                null, null, null);
    }

    public static Content documentRequest(String clientName, String firmName, String description, List<String> items, LocalDate dueDate) {
        List<String> paras = new ArrayList<>();
        paras.add(firmName + " needs the following from you" + (dueDate == null ? "." : " by " + date(dueDate) + "."));
        if (description != null && !description.isBlank()) paras.add(description.trim());
        if (items != null) for (String i : items) if (i != null && !i.isBlank()) paras.add("• " + i.trim());
        return new Content("Documents we need from you", "Documents we need", "Dear " + clientName + ",", paras,
                List.of(), null, null, "You can upload them in your client portal or reply to this email with them attached.");
    }

    public static Content deadlineReminder(String clientName, String type, LocalDate due, int days) {
        Tone tone = days <= 1 ? Tone.URGENT : days <= 7 ? Tone.WARN : Tone.INFO;
        String when = days <= 0 ? "today" : days == 1 ? "tomorrow" : "in " + days + " days";
        return new Content("Your " + label(type) + " is due " + when, "Reminder: " + label(type), "Dear " + clientName + ",",
                List.of("This is a reminder from your accountant that your " + label(type) + " is due " + when + "."),
                List.of(new Fact("Return", label(type)), new Fact("Due date", date(due))),
                new Callout(tone, days <= 1 ? "Late submission can attract SARS penalties." : "Please send us anything we still need."), null, null);
    }

    public static String label(String type) {
        return switch (type == null ? "" : type) {
            case "VAT201" -> "VAT return (VAT201)";
            case "EMP201" -> "monthly PAYE return (EMP201)";
            case "EMP501" -> "employer reconciliation (EMP501)";
            case "ITR14" -> "company income tax return (ITR14)";
            case "ITR12" -> "income tax return (ITR12)";
            case "IRP6_P1" -> "first provisional tax payment (IRP6)";
            case "IRP6_P2" -> "second provisional tax payment (IRP6)";
            case "IRP6_P3" -> "third provisional tax payment (IRP6)";
            default -> type == null ? "tax return" : type;
        };
    }

    /** Names a PDF the way people file it: "FN-0001 Acme Pty Ltd.pdf". */
    public static String pdfName(String number, String client) {
        String safe = (number + " " + (client == null ? "" : client)).replaceAll("[^\\p{L}\\p{N} ._-]", "").trim().replaceAll("\\s+", " ");
        return (safe.isEmpty() ? "fee-note" : safe) + ".pdf";
    }
}
