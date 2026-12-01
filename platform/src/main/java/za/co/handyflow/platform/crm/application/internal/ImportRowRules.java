package za.co.handyflow.platform.crm.application.internal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import za.co.handyflow.platform.crm.domain.model.LeadSource;

/**
 * The checks the add-customer form makes, applied to a row of an imported file. Pure, no database.
 *
 * Imported rows used to skip them, so a file could create customers with an email that is not an email, a ten-digit
 * VAT number with letters in it, or a phone number nobody can dial. The limits are the same as CreateCustomerRequest.
 */
public final class ImportRowRules {
    static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    static final Pattern PHONE = Pattern.compile("^(\\+|0)[\\d\\s\\-]{7,19}$");
    static final Pattern VAT = Pattern.compile("^\\d{10}$");
    static final int NAME_MAX = 255, EMAIL_MAX = 255, NOTES_MAX = 5000, TAGS_MAX = 20, TAG_MAX = 50;

    private ImportRowRules() {}

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    /** The first reason the row cannot be imported, or null. Blank optional fields are fine. */
    public static String problem(String name, String email, String phone, String vatNumber, String notes) {
        if (blank(name)) return "Name is required";
        if (name.strip().length() > NAME_MAX) return "Name cannot exceed " + NAME_MAX + " characters";
        if (!blank(email)) {
            String e = email.strip();
            if (e.length() > EMAIL_MAX) return "Email cannot exceed " + EMAIL_MAX + " characters";
            if (!EMAIL.matcher(e).matches()) return "Invalid email format: " + e;
        }
        if (!blank(phone) && !PHONE.matcher(phone.strip()).matches()) return "Phone must start with + or 0 and have 7 to 20 digits, spaces or hyphens: " + phone.strip();
        if (!blank(vatNumber) && !VAT.matcher(vatNumber.strip()).matches()) return "SA VAT number must be exactly 10 digits: " + vatNumber.strip();
        if (!blank(notes) && notes.length() > NOTES_MAX) return "Notes cannot exceed " + NOTES_MAX + " characters";
        return null;
    }

    /** The lead source named in the file ("walk in", "Walk-In" and WALK_IN all work), or null when blank or unknown. */
    public static LeadSource source(String raw) {
        if (blank(raw)) return null;
        String key = raw.strip().toUpperCase().replace('-', '_').replace(' ', '_');
        for (LeadSource s : LeadSource.values()) if (s.name().equals(key)) return s;
        return null;
    }

    /** Whether the file named a source that is not one of ours, so the row can say so instead of silently dropping it. */
    public static boolean unknownSource(String raw) { return !blank(raw) && source(raw) == null; }

    /** Tags split on semicolons or pipes (commas are the file's separator), trimmed, lower case, no empties, at most 20, each at most 50. */
    public static List<String> tags(String raw) {
        List<String> out = new ArrayList<>();
        if (blank(raw)) return out;
        for (String t : Arrays.asList(raw.split("[;|]"))) {
            if (!TagRules.isValid(t)) continue;   // empty, too long or odd characters: skipped, as before for the first two
            String v = TagRules.clean(t);
            if (v.length() > TAG_MAX || out.contains(v)) continue;
            out.add(v);
            if (out.size() == TAGS_MAX) break;
        }
        return out;
    }
}
