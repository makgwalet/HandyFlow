package za.co.handyflow.platform.bookings.domain.model;

import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * The wording of the emails to a business's customers. Pure, so the words can be tested. They speak for the business that took the booking
 * (its name, phone and address), never for HandyFlow. Every value that came from a person is escaped. Each email carries a plain-text part.
 */
public final class BookingEmailText {

    private BookingEmailText() {}

    public record Mail(String subject, String html, String text) {}

    /** Who the customer is dealing with. Any part may be missing. */
    public record Business(String name, String phone, String email, String address) {}

    /** What was booked. {@code price} may be null or zero (then it is not shown). */
    public record Facts(String customerName, String service, String withWhom, LocalDateTime start, LocalDateTime end, String number, BigDecimal price) {}

    public enum Kind { RECEIVED, CONFIRMED, RESCHEDULED, CANCELLED, REMINDER, NO_SHOW }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("EEE d MMM 'at' HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    /** "Tuesday 15 December 2026, 09:00 to 10:00". An end at midnight shows as 24:00. */
    public static String when(LocalDateTime start, LocalDateTime end) {
        String endText = end == null ? null : (end.toLocalTime().equals(java.time.LocalTime.MIDNIGHT) ? "24:00" : end.format(HM));
        return start.format(DAY) + ", " + start.format(HM) + (endText == null ? "" : " to " + endText);
    }

    public static Mail build(Kind kind, Business biz, Facts f, String reason, boolean calendarAttached, String movedFrom) {
        return build(kind, biz, f, reason, calendarAttached, movedFrom, null);
    }

    /** {@code manageUrl}: the customer's private link to see or cancel an online booking, or null. */
    public static Mail build(Kind kind, Business biz, Facts f, String reason, boolean calendarAttached, String movedFrom, String manageUrl) {
        return build(kind, biz, f, reason, calendarAttached, movedFrom, manageUrl, null);
    }

    /** The default link and bar colour when the business has no usable brand colour. */
    public static final String DEFAULT_ACCENT = "#1d4ed8";

    /** Only a plain #RRGGBB is ever written into the email's style; anything else becomes the default. */
    public static String safeAccent(String accent) {
        return accent != null && accent.matches("^#[0-9A-Fa-f]{6}$") ? accent : DEFAULT_ACCENT;
    }

    /** {@code accent}: the business's brand colour as #RRGGBB, or null. */
    public static Mail build(Kind kind, Business biz, Facts f, String reason, boolean calendarAttached, String movedFrom, String manageUrl, String accent) {
        String color = safeAccent(accent);
        String name = has(biz.name()) ? biz.name() : "us";
        String hi = "Hi " + firstName(f.customerName()) + ",";
        String subject, line;
        switch (kind) {
            case RECEIVED -> { subject = "We have your booking request, " + biz.name(); line = "We have received your booking. We will confirm it shortly."; }
            case RESCHEDULED -> { subject = "Your booking at " + name + " has moved"; line = "Your booking has been moved to a new time."; }
            case NO_SHOW -> { subject = "We missed you at " + name; line = "We did not see you for your booking. If something came up, we would be glad to find you another time."; }
            case CANCELLED -> { subject = "Your booking at " + name + " is cancelled"; line = "Your booking has been cancelled."; }
            case REMINDER -> { subject = "Reminder: your booking at " + name + ", " + f.start().format(SHORT); line = "This is a reminder of your booking."; }
            default -> { subject = "Your booking at " + name + " is confirmed"; line = "Your booking is confirmed."; }
        }
        if (kind == Kind.RECEIVED && !has(biz.name())) subject = "We have your booking request";

        StringBuilder t = new StringBuilder(hi).append("\n\n").append(line).append("\n\n");
        StringBuilder h = new StringBuilder("<div style=\"font-family:Arial,sans-serif;font-size:15px;color:#1f2937;max-width:520px\"><div style=\"height:5px;background:" + color + ";border-radius:3px;margin-bottom:16px\"></div>");
        h.append("<p>").append(esc(hi)).append("</p><p>").append(esc(line)).append("</p><table style=\"border-collapse:collapse;margin:12px 0\">");
        fact(t, h, "What", f.service());
        if (has(f.withWhom())) fact(t, h, "With", f.withWhom());
        fact(t, h, kind == Kind.CANCELLED || kind == Kind.NO_SHOW ? "Was" : "When", when(f.start(), f.end()));
        if (kind == Kind.RESCHEDULED && has(movedFrom)) fact(t, h, "Was", movedFrom);
        if (f.price() != null && f.price().signum() > 0 && kind != Kind.CANCELLED && kind != Kind.NO_SHOW) fact(t, h, "Price", DocumentFormat.money(f.price()));
        fact(t, h, "Reference", f.number());
        if (kind == Kind.CANCELLED && has(reason)) fact(t, h, "Reason", reason);
        h.append("</table>");

        String contact = contactLine(biz);
        String closing = kind == Kind.CANCELLED ? "We hope to see you another time."
                : kind == Kind.NO_SHOW ? "To book again, please contact us."
                : "To change or cancel, please contact us as early as you can.";
        if (calendarAttached) closing += kind == Kind.CANCELLED ? " The attached calendar file removes it from your calendar." : " The attached calendar file adds it to your calendar.";
        t.append('\n').append(closing).append('\n');
        h.append("<p>").append(esc(closing)).append("</p>");
        if (has(manageUrl) && kind != Kind.CANCELLED && kind != Kind.NO_SHOW) {
            t.append("\nSee your booking or cancel it here: ").append(manageUrl).append('\n');
            h.append("<p><a href=\"").append(esc(manageUrl)).append("\" style=\"color:" + color + "\">See your booking or cancel it</a></p>");
        }
        if (has(contact)) { t.append(contact).append('\n'); h.append("<p style=\"color:#6b7280;font-size:13px\">").append(esc(contact)).append("</p>"); }
        if (has(biz.name())) { t.append('\n').append(biz.name()).append('\n'); if (has(biz.address())) t.append(biz.address()).append('\n'); h.append("<p style=\"color:" + color + "\"><b>").append(esc(biz.name())).append("</b>"); if (has(biz.address())) h.append("<br>").append(esc(biz.address())); h.append("</p>"); }
        h.append("</div>");
        return new Mail(subject, h.toString(), t.toString());
    }

    private static String contactLine(Business b) {
        StringBuilder s = new StringBuilder();
        if (has(b.phone())) s.append("Phone ").append(b.phone());
        if (has(b.email())) { if (s.length() > 0) s.append(", "); s.append("email ").append(b.email()); }
        return s.length() == 0 ? "" : "Questions? " + s + ".";
    }

    private static void fact(StringBuilder t, StringBuilder h, String k, String v) {
        t.append(k).append(": ").append(v).append('\n');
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
