package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The words and the calendar file for an interview email: the invitation, a change of time, a cancellation and the reminder.
 * Pure text, no sending. Times are shown in South African time. It names the agency and the role, never the client, because the
 * client is not for the candidate to know until the agency says so.
 */
public final class RecAgencyInterviewInvite {
    private RecAgencyInterviewInvite() {}

    public enum Kind { INVITE, UPDATE, CANCEL, REMINDER }

    public static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'at' HH:mm", Locale.ENGLISH).withZone(ZONE);
    private static final DateTimeFormatter ICS_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    public record Details(UUID interviewId, int sequence, String agencyName, String agencyEmail, String agencyPhone,
                          String candidateName, String candidateEmail, String roleTitle, int round, String interviewKind,
                          Instant start, int durationMinutes, String location, String interviewer, String replyUrl) {
        /** Without a reply link. */
        public Details(UUID interviewId, int sequence, String agencyName, String agencyEmail, String agencyPhone,
                       String candidateName, String candidateEmail, String roleTitle, int round, String interviewKind,
                       Instant start, int durationMinutes, String location, String interviewer) {
            this(interviewId, sequence, agencyName, agencyEmail, agencyPhone, candidateName, candidateEmail, roleTitle, round,
                    interviewKind, start, durationMinutes, location, interviewer, null);
        }
    }

    public record Email(String subject, String text, String html, String ics, String icsMethod) {}

    /** "Thursday, 3 December 2026 at 14:00", in South African time. */
    public static String whenText(Instant at) {
        return WHEN.format(at);
    }

    public static Email build(Kind kind, Details d) {
        String agency = isBlank(d.agencyName()) ? "Our recruitment team" : d.agencyName().trim();
        String first = firstName(d.candidateName());
        String role = isBlank(d.roleTitle()) ? "the role" : d.roleTitle().trim();
        String when = WHEN.format(d.start());

        String subject = switch (kind) {
            case INVITE -> "Interview invitation: " + role;
            case UPDATE -> "Interview time changed: " + role;
            case CANCEL -> "Interview cancelled: " + role;
            case REMINDER -> "Reminder: your interview for " + role + " on " + DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH).withZone(ZONE).format(d.start());
        };
        String opening = switch (kind) {
            case INVITE -> agency + " would like to interview you for the " + role + " role" + (d.round() > 1 ? " (round " + d.round() + ")" : "") + ".";
            case UPDATE -> "The time of your interview for the " + role + " role has changed. Please use the new details below.";
            case CANCEL -> "Your interview for the " + role + " role on " + when + " has been cancelled. We are sorry for the inconvenience and will be in touch if it is rearranged.";
            case REMINDER -> "A reminder that you have an interview for the " + role + " role coming up.";
        };

        List<String[]> rows = new ArrayList<>();
        if (kind != Kind.CANCEL) {
            rows.add(new String[]{"When", when + " (South African time)"});
            rows.add(new String[]{"How long", d.durationMinutes() + " minutes"});
            rows.add(new String[]{"How", howLine(d)});
            if (!isBlank(d.interviewer())) rows.add(new String[]{"Speaking with", d.interviewer().trim()});
        }
        boolean link = kind != Kind.CANCEL && !isBlank(d.replyUrl());
        String closing = kind == Kind.CANCEL
                ? "If you have any questions, reply to this email."
                : link ? "Please tell us if you can make it, using the link below. If you cannot, say so and we will find another time."
                : "If you cannot make it, please reply to this email as soon as you can so we can find another time.";
        String contact = (isBlank(d.agencyEmail()) ? "" : d.agencyEmail().trim()) + (isBlank(d.agencyPhone()) ? "" : (isBlank(d.agencyEmail()) ? "" : " · ") + d.agencyPhone().trim());

        StringBuilder text = new StringBuilder("Hi ").append(first).append(",\n\n").append(opening).append("\n\n");
        for (String[] r : rows) text.append(r[0]).append(": ").append(r[1]).append('\n');
        text.append('\n').append(closing).append('\n');
        if (link) text.append(d.replyUrl().trim()).append('\n');
        text.append('\n').append(agency);
        if (!contact.isEmpty()) text.append('\n').append(contact);
        text.append('\n');

        StringBuilder html = new StringBuilder("<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:14px;color:#1f2937;max-width:560px\">")
                .append("<p>Hi ").append(esc(first)).append(",</p><p>").append(esc(opening)).append("</p>");
        if (!rows.isEmpty()) {
            html.append("<table style=\"border-collapse:collapse;margin:12px 0\">");
            for (String[] r : rows) {
                html.append("<tr><td style=\"padding:4px 16px 4px 0;color:#6b7280;vertical-align:top\">").append(esc(r[0])).append("</td><td style=\"padding:4px 0\">")
                        .append(isLink(r[1]) ? "<a href=\"" + esc(r[1]) + "\">" + esc(r[1]) + "</a>" : linkify(r[1])).append("</td></tr>");
            }
            html.append("</table>");
        }
        html.append("<p>").append(esc(closing)).append("</p>");
        if (link) html.append("<p><a href=\"").append(esc(d.replyUrl().trim())).append("\" style=\"display:inline-block;background:#1e3a5f;color:#ffffff;padding:10px 18px;border-radius:6px;text-decoration:none;font-weight:bold\">Confirm or decline</a></p>");
        html.append("<p>").append(esc(agency));
        if (!contact.isEmpty()) html.append("<br>").append(esc(contact));
        html.append("</p></div>");

        return new Email(subject, text.toString(), html.toString(), ics(kind, d, agency, role), kind == Kind.CANCEL ? "CANCEL" : "REQUEST");
    }

    /** The text message: short, with the reply link. Names the agency and the role, never the client. */
    public static String smsText(Details d) {
        String agency = isBlank(d.agencyName()) ? "Your recruiter" : d.agencyName().trim();
        String role = isBlank(d.roleTitle()) ? "the role" : d.roleTitle().trim();
        String when = DateTimeFormatter.ofPattern("EEE d MMM 'at' HH:mm", Locale.ENGLISH).withZone(ZONE).format(d.start());
        return "Hi " + firstName(d.candidateName()) + ", " + agency + ": interview for " + role + " on " + when + ". "
                + (isBlank(d.replyUrl()) ? "Reply to confirm." : "Confirm or decline: " + d.replyUrl().trim());
    }

    /** "Video call: https://..." / "We will call you on 082 ..." / "At 12 Main Road, Sandton". */
    public static String howLine(Details d) {
        String loc = isBlank(d.location()) ? null : d.location().trim();
        return switch (d.interviewKind() == null ? "" : d.interviewKind()) {
            case "PHONE" -> loc == null ? "Phone call, we will call you" : "Phone call, we will call you on " + loc;
            case "VIDEO" -> loc == null ? "Video call, the link will follow" : "Video call: " + loc;
            case "IN_PERSON" -> loc == null ? "In person, the address will follow" : "In person at " + loc;
            default -> loc == null ? "" : loc;
        };
    }

    // ── Calendar file ────────────────────────────────────────────────────────

    static String ics(Kind kind, Details d, String agency, String role) {
        boolean cancel = kind == Kind.CANCEL;
        Instant end = d.start().plusSeconds(d.durationMinutes() * 60L);
        List<String> lines = new ArrayList<>(List.of(
                "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//HandyFlow//Recruitment Agency//EN", "CALSCALE:GREGORIAN",
                "METHOD:" + (cancel ? "CANCEL" : "REQUEST"),
                "BEGIN:VEVENT",
                "UID:" + d.interviewId() + "@handyflow",
                "SEQUENCE:" + d.sequence(),
                "DTSTAMP:" + ICS_TIME.format(Instant.now()),
                "DTSTART:" + ICS_TIME.format(d.start()),
                "DTEND:" + ICS_TIME.format(end),
                "SUMMARY:" + escIcs("Interview: " + role),
                "STATUS:" + (cancel ? "CANCELLED" : "CONFIRMED")));
        String loc = isBlank(d.location()) ? null : d.location().trim();
        if (loc != null && !cancel) lines.add("LOCATION:" + escIcs(loc));
        lines.add("DESCRIPTION:" + escIcs(cancel ? "This interview has been cancelled." : agency + " interview for " + role + ". " + howLine(d)));
        if (!isBlank(d.agencyEmail())) lines.add("ORGANIZER;CN=" + escParam(agency) + ":mailto:" + d.agencyEmail().trim());
        if (!isBlank(d.candidateEmail())) lines.add("ATTENDEE;CN=" + escParam(d.candidateName() == null ? "Candidate" : d.candidateName()) + ";RSVP=FALSE:mailto:" + d.candidateEmail().trim());
        if (!cancel) {
            lines.addAll(List.of("BEGIN:VALARM", "ACTION:DISPLAY", "DESCRIPTION:Interview in one hour", "TRIGGER:-PT1H", "END:VALARM"));
        }
        lines.add("END:VEVENT");
        lines.add("END:VCALENDAR");
        StringBuilder out = new StringBuilder();
        for (String l : lines) out.append(fold(l)).append("\r\n");
        return out.toString();
    }

    /** Lines in a calendar file may not run past 75 characters; a longer one is continued on the next line after a space. */
    static String fold(String line) {
        if (line.length() <= 75) return line;
        StringBuilder sb = new StringBuilder(line.substring(0, 75));
        for (int i = 75; i < line.length(); i += 74) sb.append("\r\n ").append(line, i, Math.min(line.length(), i + 74));
        return sb.toString();
    }

    static String escIcs(String s) {
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "");
    }

    /** Names inside a parameter cannot hold quotes, colons, semicolons or commas. */
    static String escParam(String s) {
        return "\"" + s.replaceAll("[\"\\r\\n;:,]", " ").trim() + "\"";
    }

    // ── Small helpers ────────────────────────────────────────────────────────

    public static String firstName(String full) {
        if (isBlank(full)) return "there";
        return full.trim().split("\\s+")[0];
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static boolean isLink(String s) {
        return s != null && (s.startsWith("http://") || s.startsWith("https://")) && !s.contains(" ");
    }

    /** Turns a web address inside a line into a link, leaving the rest as plain escaped text. */
    private static String linkify(String s) {
        int i = s.indexOf("http");
        if (i < 0 || !(s.startsWith("http://", i) || s.startsWith("https://", i))) return esc(s);
        int end = s.indexOf(' ', i);
        String url = end < 0 ? s.substring(i) : s.substring(i, end);
        String after = end < 0 ? "" : s.substring(end);
        return esc(s.substring(0, i)) + "<a href=\"" + esc(url) + "\">" + esc(url) + "</a>" + esc(after);
    }

    private static boolean isBlank(String s) { return s == null || s.isBlank(); }
}
