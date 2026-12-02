package za.co.handyflow.platform.desk.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The small form behind a service-catalogue item: which questions to ask, and whether the answers given
 * are acceptable. Pure rules, no state. The same checks run for staff and for the anonymous portal.
 */
public final class DeskCatalogueForm {

    public static final int MAX_FIELDS = 20;
    public static final int MAX_OPTIONS = 20;
    public static final Set<String> TYPES = Set.of("TEXT", "TEXTAREA", "NUMBER", "DATE", "SELECT", "YES_NO");

    /** One question. {@code options} is only used by SELECT. */
    public record Field(String key, String label, String type, boolean required, List<String> options) {}

    private DeskCatalogueForm() {}

    /** Message when the form definition cannot be saved, otherwise null. */
    public static String definitionError(List<Field> fields) {
        if (fields == null) return null;
        if (fields.size() > MAX_FIELDS) return "A form can have at most " + MAX_FIELDS + " questions.";
        Set<String> keys = new HashSet<>();
        for (Field f : fields) {
            if (f == null) return "A question is empty.";
            if (f.key() == null || !f.key().matches("[a-z][a-z0-9_]{0,39}")) {
                return "Question keys use lower-case letters, digits and underscores, starting with a letter (maximum 40).";
            }
            if (!keys.add(f.key())) return "Two questions share the key '" + f.key() + "'.";
            if (f.label() == null || f.label().isBlank() || f.label().strip().length() > 100) {
                return "Every question needs a label of up to 100 characters.";
            }
            if (f.type() == null || !TYPES.contains(f.type())) return "Question '" + f.label().strip() + "' has an unknown type.";
            if ("SELECT".equals(f.type())) {
                List<String> o = f.options() == null ? List.of() : f.options();
                if (o.size() < 2 || o.size() > MAX_OPTIONS) return "Question '" + f.label().strip() + "' needs 2 to " + MAX_OPTIONS + " choices.";
                Set<String> seen = new HashSet<>();
                for (String s : o) {
                    if (s == null || s.isBlank() || s.strip().length() > 100) return "Choices must be 1 to 100 characters.";
                    if (!seen.add(s.strip())) return "Question '" + f.label().strip() + "' lists the choice '" + s.strip() + "' twice.";
                }
            }
        }
        return null;
    }

    /** First problem with the answers, or null when they are acceptable. */
    public static String answerError(List<Field> fields, Map<String, String> answers) {
        Map<String, String> given = answers == null ? Map.of() : answers;
        Set<String> known = new HashSet<>();
        for (Field f : fields) known.add(f.key());
        for (String k : given.keySet()) {
            if (!known.contains(k)) return "Unknown question: " + k;
        }
        for (Field f : fields) {
            String raw = clean(f, given.get(f.key()));
            if (raw.isEmpty()) {
                if (f.required()) return f.label() + " is required.";
                continue;
            }
            switch (f.type()) {
                case "TEXT" -> { if (raw.length() > 200) return f.label() + " is too long (maximum 200 characters)."; }
                case "TEXTAREA" -> { if (raw.length() > 2000) return f.label() + " is too long (maximum 2000 characters)."; }
                case "NUMBER" -> {
                    if (raw.length() > 20) return f.label() + " must be a number.";
                    try { new BigDecimal(raw); } catch (NumberFormatException e) { return f.label() + " must be a number."; }
                }
                case "DATE" -> {
                    try { LocalDate.parse(raw); } catch (DateTimeParseException e) { return f.label() + " must be a date (yyyy-mm-dd)."; }
                }
                case "SELECT" -> {
                    List<String> o = f.options() == null ? List.of() : f.options();
                    if (o.stream().noneMatch(s -> s.strip().equals(raw))) return f.label() + " is not one of the choices.";
                }
                case "YES_NO" -> { if (!raw.equals("YES") && !raw.equals("NO")) return f.label() + " must be Yes or No."; }
                default -> { return f.label() + " has an unknown type."; }
            }
        }
        return null;
    }

    /** Accepted answers in form order, trimmed, blanks left out. Call only after {@link #answerError} is null. */
    public static Map<String, String> cleaned(List<Field> fields, Map<String, String> answers) {
        Map<String, String> out = new LinkedHashMap<>();
        Map<String, String> given = answers == null ? Map.of() : answers;
        for (Field f : fields) {
            String v = clean(f, given.get(f.key()));
            if (!v.isEmpty()) out.put(f.key(), v);
        }
        return out;
    }

    /** Plain-text lines "Label: answer" for the ticket description. */
    public static String describe(List<Field> fields, Map<String, String> cleaned) {
        List<String> lines = new ArrayList<>();
        for (Field f : fields) {
            String v = cleaned.get(f.key());
            if (v == null) continue;
            String shown = "YES_NO".equals(f.type()) ? ("YES".equals(v) ? "Yes" : "No") : v;
            lines.add(f.label().strip() + ": " + shown);
        }
        return String.join("\n", lines);
    }

    private static String clean(Field f, String v) {
        if (v == null) return "";
        String t = v.strip();
        return "TEXTAREA".equals(f.type()) ? t : t.replaceAll("[\\r\\n\\t]+", " ");
    }
}
