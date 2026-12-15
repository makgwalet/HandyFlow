package za.co.handyflow.platform.bookings.domain.model;

import za.co.handyflow.platform.shared.document.DocumentFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the Bookings PDFs say, worked out in plain Java so it can be tested and the templates only have to print it. Pure.
 * Two documents: the confirmation a customer receives, and the day sheet the front desk prints.
 */
public final class BookingDocumentModel {

    private BookingDocumentModel() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm", Locale.ENGLISH);

    /** The business as printed: name and the lines under it (address, phone, email). */
    public record Business(String name, List<String> lines) {
        public static Business of(String name, String address, String phone, String email) {
            List<String> l = new ArrayList<>();
            if (has(address)) l.add(address);
            List<String> contact = new ArrayList<>();
            if (has(phone)) contact.add("Phone " + phone);
            if (has(email)) contact.add(email);
            if (!contact.isEmpty()) l.add(String.join("  ·  ", contact));
            return new Business(has(name) ? name : "Your appointment", l);
        }
        public String footer() {
            return name + (lines.isEmpty() ? "" : "  ·  " + String.join("  ·  ", lines));
        }
    }

    // ── Confirmation ──────────────────────────────────────────────────────────

    public record Row(String label, String value) {}

    public record Confirmation(Business business, String heading, String statusLine, String number, List<Row> rows, String instructions, String issuedText, String footerLine) {
        public boolean hasInstructions() { return has(instructions); }
    }

    public record ConfirmationFacts(String status, String number, String customerName, String service, String withWhom, LocalDate date, LocalTime start, LocalTime end,
                                    BigDecimal price, String notes) {}

    public static Confirmation confirmation(Business biz, ConfirmationFacts f, LocalDateTime issuedAt) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Reference", f.number()));
        if (has(f.customerName())) rows.add(new Row("Booked for", f.customerName()));
        rows.add(new Row("Service", f.service()));
        if (has(f.withWhom())) rows.add(new Row("With", f.withWhom()));
        rows.add(new Row("Date", f.date().format(DAY)));
        rows.add(new Row("Time", timeRange(f.start(), f.end())));
        if (f.price() != null && f.price().signum() > 0) rows.add(new Row("Price", DocumentFormat.money(f.price())));
        if (has(f.notes())) rows.add(new Row("Notes", f.notes()));
        String statusLine = switch (f.status() == null ? "" : f.status()) {
            case "PENDING" -> "Your booking has been received and is waiting to be confirmed";
            case "CANCELLED" -> "This booking has been cancelled";
            case "COMPLETED" -> "This appointment has been completed";
            default -> "Your appointment is confirmed";
        };
        boolean live = "CONFIRMED".equals(f.status()) || "PENDING".equals(f.status()) || f.status() == null;
        return new Confirmation(biz, "Booking confirmation", statusLine, f.number(), rows,
                live ? "Please arrive a few minutes early. If you need to cancel or move your appointment, contact us as soon as you can so we can offer the time to someone else." : null,
                "Issued " + issuedAt.format(STAMP), biz.footer());
    }

    // ── Day sheet ─────────────────────────────────────────────────────────────

    public record SheetFacts(LocalTime start, LocalTime end, String customer, String phone, String service, String staff, String status, String notes, String room) {
        /** A booking with no room. */
        public SheetFacts(LocalTime start, LocalTime end, String customer, String phone, String service, String staff, String status, String notes) {
            this(start, end, customer, phone, service, staff, status, notes, null);
        }
    }

    public record SheetRow(String time, String customer, String phone, String service, String staff, String status, String notes, String room) {
        public boolean hasNotes() { return has(notes); }
    }

    public record DaySheet(Business business, String heading, String dateText, String scope, List<SheetRow> rows, String summary, String issuedText, String footerLine) {
        public boolean isEmpty() { return rows.isEmpty(); }
        /** The Room column is printed only when at least one booking that day is in a room, so a business without rooms sees the same sheet as before. */
        public boolean showRooms() { return rows.stream().anyMatch(r -> has(r.room())); }
    }

    /** {@code facts} are expected in the order they should print (the service orders them). {@code scope} is "All staff" or one person's name. */
    public static DaySheet daySheet(Business biz, LocalDate date, String scope, List<SheetFacts> facts, LocalDateTime issuedAt) {
        List<SheetRow> rows = new ArrayList<>();
        for (SheetFacts f : facts) {
            rows.add(new SheetRow(timeRange(f.start(), f.end()), nz(f.customer(), "Walk-in"), nz(f.phone(), ""), nz(f.service(), ""), nz(f.staff(), "Not assigned"),
                    statusText(f.status()), nz(f.notes(), ""), nz(f.room(), "")));
        }
        int n = rows.size();
        String summary = n == 0 ? "Nothing booked." : n + (n == 1 ? " booking" : " bookings");
        return new DaySheet(biz, "Day sheet", date.format(DAY), scope, rows, summary, "Printed " + issuedAt.format(STAMP), biz.footer());
    }

    static String statusText(String s) {
        if (s == null) return "";
        return switch (s) {
            case "PENDING" -> "Waiting";
            case "CONFIRMED" -> "Confirmed";
            case "IN_PROGRESS" -> "In progress";
            case "COMPLETED" -> "Done";
            case "CANCELLED" -> "Cancelled";
            case "NO_SHOW" -> "No-show";
            default -> s;
        };
    }

    /** "09:00 to 10:00"; an end at midnight shows as 24:00. */
    public static String timeRange(LocalTime start, LocalTime end) {
        DateTimeFormatter hm = DateTimeFormatter.ofPattern("HH:mm");
        String e = end == null ? "" : (end.equals(LocalTime.MIDNIGHT) ? "24:00" : end.format(hm));
        return start.format(hm) + (e.isEmpty() ? "" : " to " + e);
    }

    private static String nz(String s, String fallback) { return has(s) ? s.trim() : fallback; }

    private static boolean has(String s) { return s != null && !s.isBlank(); }
}
