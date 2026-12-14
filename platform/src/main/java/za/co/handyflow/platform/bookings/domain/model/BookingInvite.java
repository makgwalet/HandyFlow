package za.co.handyflow.platform.bookings.domain.model;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * A calendar file (.ics) for one booking so the customer can add it to their phone. Pure: no Spring, no clock.
 * The UID is the booking's id, so a moved time or a cancellation replaces the earlier entry instead of adding a second one.
 * The sequence must go up with every change; {@link #sequenceFor} gives one that does without a column in the database.
 */
public final class BookingInvite {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    private BookingInvite() {}

    /** Minutes since 1 Jan 2020 at the time of the last change: always larger after a later change, and small enough for an int for centuries. */
    public static int sequenceFor(java.time.Instant lastChanged) {
        if (lastChanged == null) return 0;
        long minutes = (lastChanged.getEpochSecond() - 1_577_836_800L) / 60;
        return (int) Math.max(0, Math.min(minutes, Integer.MAX_VALUE));
    }

    public static String build(String uid, String summary, String location, String description,
                               LocalDateTime start, LocalDateTime end, String zone, boolean cancelled,
                               int sequence, LocalDateTime nowUtc) {
        ZoneId z = safeZone(zone);
        StringBuilder b = new StringBuilder();
        line(b, "BEGIN:VCALENDAR");
        line(b, "VERSION:2.0");
        line(b, "PRODID:-//HandyFlow//Bookings//EN");
        line(b, "CALSCALE:GREGORIAN");
        line(b, "METHOD:" + (cancelled ? "CANCEL" : "PUBLISH"));
        line(b, "BEGIN:VEVENT");
        line(b, "UID:" + uid + "@handyflow-bookings");
        line(b, "DTSTAMP:" + UTC.format(nowUtc));
        line(b, "SEQUENCE:" + sequence);
        line(b, "DTSTART:" + UTC.format(utc(start, z)));
        line(b, "DTEND:" + UTC.format(utc(end, z)));
        line(b, "SUMMARY:" + escape(summary));
        if (location != null && !location.isBlank()) line(b, "LOCATION:" + escape(location));
        if (description != null && !description.isBlank()) line(b, "DESCRIPTION:" + escape(description));
        line(b, "STATUS:" + (cancelled ? "CANCELLED" : "CONFIRMED"));
        line(b, "END:VEVENT");
        line(b, "END:VCALENDAR");
        return b.toString();
    }

    private static LocalDateTime utc(LocalDateTime wall, ZoneId z) {
        return wall.atZone(z).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private static ZoneId safeZone(String zone) {
        try { return ZoneId.of(zone == null || zone.isBlank() ? "Africa/Johannesburg" : zone); }
        catch (Exception e) { return ZoneId.of("Africa/Johannesburg"); }
    }

    /** Commas, semicolons, backslashes and line breaks have meaning in the format. */
    static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    /** Lines end in CRLF and may not be longer than 75 bytes: longer ones continue on a line that starts with a space. */
    private static void line(StringBuilder out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) { out.append(text).append("\r\n"); return; }
        StringBuilder cur = new StringBuilder();
        int curBytes = 0;
        boolean first = true;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int n = ch.getBytes(StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (curBytes + n > limit) {
                out.append(first ? "" : " ").append(cur).append("\r\n");
                cur.setLength(0); curBytes = 0; first = false;
            }
            cur.append(ch); curBytes += n; i += Character.charCount(cp);
        }
        if (cur.length() > 0) out.append(first ? "" : " ").append(cur).append("\r\n");
    }
}
