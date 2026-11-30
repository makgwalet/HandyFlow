package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Custom fields on quotes and invoices: what a field is, whether a value fits it, and what prints. Pure. */
public final class CustomFieldRules {

    public static final List<String> TYPES = List.of("TEXT", "NUMBER", "DATE");
    public static final List<String> APPLIES = List.of("INVOICE", "QUOTE");
    public static final int MAX_FIELDS = 20;
    public static final int MAX_VALUE = 200;

    private static final Pattern NUMBER = Pattern.compile("-?\\d{1,12}(\\.\\d{1,4})?");

    private CustomFieldRules() {}

    public record Def(UUID id, String label, String type, boolean required, boolean print, boolean active) {}

    public static String labelProblem(String label) {
        if (label == null || label.isBlank()) return "The field needs a name.";
        if (label.trim().length() > 60) return "The field name can be at most 60 characters.";
        return null;
    }

    public static String defProblem(String appliesTo, String type, String label) {
        if (!APPLIES.contains(appliesTo)) return "A field is for quotes or invoices.";
        if (!TYPES.contains(type)) return "The type must be text, number or date.";
        return labelProblem(label);
    }

    /** Null when the value fits the field's type. A blank value always fits (it clears the field). */
    public static String valueProblem(String type, String label, String value) {
        if (value == null || value.isBlank()) return null;
        String v = value.trim();
        if (v.length() > MAX_VALUE) return label + " can be at most " + MAX_VALUE + " characters.";
        if ("NUMBER".equals(type)) {
            if (!NUMBER.matcher(v).matches()) return label + " must be a number.";
            try { new BigDecimal(v); } catch (NumberFormatException e) { return label + " must be a number."; }
        }
        if ("DATE".equals(type)) {
            try { LocalDate.parse(v); } catch (Exception e) { return label + " must be a date (2026-03-31)."; }
        }
        return null;
    }

    /** What is wrong with these values for these fields, or null. Only active fields count; a required one must have a value. */
    public static String check(List<Def> defs, Map<UUID, String> values) {
        List<String> problems = new ArrayList<>();
        Map<UUID, String> given = values == null ? Map.of() : values;
        for (UUID id : given.keySet()) {
            if (defs.stream().noneMatch(d -> d.id().equals(id) && d.active())) return "One of the fields no longer exists.";
        }
        for (Def d : defs) {
            if (!d.active()) continue;
            String v = given.get(d.id());
            String p = valueProblem(d.type(), d.label(), v);
            if (p != null) problems.add(p);
            else if (d.required() && (v == null || v.isBlank())) problems.add(d.label() + " is required.");
        }
        return problems.isEmpty() ? null : String.join(" ", problems);
    }

    /** "Label: value" lines for the fields that print and have a value, in field order. */
    public static List<String> printLines(List<Def> defs, Map<UUID, String> values) {
        List<String> out = new ArrayList<>();
        if (values == null) return out;
        for (Def d : defs) {
            String v = values.get(d.id());
            if (d.active() && d.print() && v != null && !v.isBlank()) out.add(d.label().trim() + ": " + v.trim());
        }
        return out;
    }

    /** The document notes with the printed fields on lines after them. */
    public static String withPrinted(String notes, List<String> lines) {
        if (lines == null || lines.isEmpty()) return notes;
        String extra = String.join("\n", lines);
        return notes == null || notes.isBlank() ? extra : notes.trim() + "\n\n" + extra;
    }
}
