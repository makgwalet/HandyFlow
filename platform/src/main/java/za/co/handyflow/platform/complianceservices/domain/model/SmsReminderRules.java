package za.co.handyflow.platform.complianceservices.domain.model;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Pattern;

/** When a client is sent an SMS about a deadline, and what it says. Pure rules; nothing here sends anything. */
public final class SmsReminderRules {

    /** One SMS segment in the GSM-7 alphabet. Longer texts are split into several paid segments, and any character outside GSM-7 (like an ellipsis) makes it 70 per segment. */
    public static final int MAX_LENGTH = 160;
    public static final int MIN_NOTE = 10;
    public static final String WEEK_AHEAD = "WEEK_AHEAD";
    public static final String DAY_BEFORE = "DAY_BEFORE";
    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{7,14}$");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private SmsReminderRules() {}

    /** Spaces and dashes are tidied away; the number must then be in international form. Never guesses a country. */
    public static String normalisePhone(String raw) {
        if (raw == null) throw new IllegalArgumentException("A cell number is needed");
        String p = raw.replaceAll("[\\s\\-()]", "");
        if (!E164.matcher(p).matches()) throw new IllegalArgumentException("Give the number in international form, for example +27821234567");
        return p;
    }

    public static String requireNote(String note, String what) {
        if (note == null || note.trim().length() < MIN_NOTE) throw new IllegalArgumentException(what + " needs at least " + MIN_NOTE + " characters");
        return note.trim();
    }

    /** Which reminder, if any, is due today. A missed run catches up, because the log stops a repeat. Overdue deadlines get nothing here. */
    public static String kindFor(LocalDate dueDate, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, dueDate);
        if (days < 0 || days > 7) return null;
        return days <= 1 ? DAY_BEFORE : WEEK_AHEAD;
    }

    private static final int PRACTICE_MAX = 24;

    /** Keeps only characters that are plain GSM-7 (letters, digits and common punctuation), so a text stays one 160-character segment. */
    static String gsm(String s) {
        if (s == null) return "";
        String plain = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return plain.replaceAll("[^A-Za-z0-9 .,:;!?()/&'+%@=_-]", "").replaceAll(" +", " ").trim();
    }

    /** The practice's name as the start of the text, so the client knows who it is from. */
    static String sender(String practice) {
        String p = gsm(practice);
        if (p.isEmpty()) return "Your adviser";
        return p.length() > PRACTICE_MAX ? p.substring(0, PRACTICE_MAX).trim() : p;
    }

    /** One 160-character, GSM-7 text that starts with the practice's name. */
    public static String message(String practice, String description, LocalDate dueDate, LocalDate today) {
        String kind = kindFor(dueDate, today);
        if (kind == null) throw new IllegalArgumentException("Nothing is due to be sent for this date");
        String from = sender(practice);
        String lead = from + ": " + (DAY_BEFORE.equals(kind) ? (dueDate.equals(today) ? "due today - " : "due tomorrow - ") : "reminder - ");
        String tail = " (" + dueDate.format(DATE) + "). Questions or to stop these SMS? Tell us.";
        String what = gsm(description);
        if (what.isEmpty()) what = "a compliance deadline";
        int room = MAX_LENGTH - lead.length() - tail.length();
        if (what.length() > room) what = what.substring(0, Math.max(0, room - 3)).trim() + "...";
        return lead + what + tail;
    }

    public static String outcomeText(String outcome) {
        return "HANDED_OVER".equals(outcome) ? "Handed to the SMS provider (delivery is not confirmed)" : "Could not be handed over";
    }
}
