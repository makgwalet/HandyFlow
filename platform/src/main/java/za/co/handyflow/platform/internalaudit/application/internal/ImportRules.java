package za.co.handyflow.platform.internalaudit.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Pure rules for importing journals or bank payments from a CSV file. All or nothing: one bad row stops the whole file. */
public final class ImportRules {
    private ImportRules() {}

    public static final String CODE = "AUDIT_IMPORT";
    public static final int MAX_ROWS = 5000, MAX_TOTAL_ROWS = 100_000, MAX_CHARS = 2_000_000, MAX_ERRORS = 20;
    public static final Set<String> KINDS = Set.of("JOURNAL", "BANK");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    public record Row(int rowNo, LocalDate date, String number, BigDecimal amount, String type, String description, String reference) {}
    public record Parsed(List<Row> rows, List<String> errors, boolean tooManyErrors) {
        public boolean ok() { return errors.isEmpty() && !rows.isEmpty(); }
    }

    public static String kindProblem(String kind) { return kind != null && KINDS.contains(kind) ? null : "Choose what the file holds: JOURNAL or BANK."; }

    /** Splits one CSV line, honouring double quotes. A quoted line break is not supported. */
    static List<String> split(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') { if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; } else quoted = false; }
                else cur.append(c);
            } else if (c == '"') quoted = true;
            else if (c == ',') { out.add(cur.toString().trim()); cur.setLength(0); }
            else cur.append(c);
        }
        out.add(cur.toString().trim());
        return out;
    }

    public static Parsed parse(String kind, String csv, LocalDate today) {
        List<Row> rows = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        String kp = kindProblem(kind);
        if (kp != null) return new Parsed(rows, List.of(kp), false);
        if (csv == null || csv.isBlank()) return new Parsed(rows, List.of("The file is empty."), false);
        if (csv.length() > MAX_CHARS) return new Parsed(rows, List.of("The file is too large (2 million characters at most)."), false);
        String[] lines = csv.replace("\uFEFF", "").split("\r?\n");
        List<String> head = split(lines[0]).stream().map(h -> h.toLowerCase(Locale.ROOT)).toList();
        int iDate = head.indexOf("date"), iAmount = head.indexOf("amount"), iDesc = head.indexOf("description"), iRef = head.indexOf("reference"),
                iNum = head.indexOf("number"), iType = head.indexOf("type");
        if (iDate < 0 || iAmount < 0) return new Parsed(rows, List.of("The first line must name the columns, and must include date and amount."), false);
        boolean tooMany = false;
        for (int n = 1; n < lines.length; n++) {
            if (lines[n].isBlank()) continue;
            if (rows.size() >= MAX_ROWS) { errors.add("The file has more than " + MAX_ROWS + " rows. Split it."); break; }
            List<String> f = split(lines[n]);
            int before = errors.size();
            LocalDate date = null; BigDecimal amount = null;
            try { date = LocalDate.parse(cell(f, iDate)); } catch (DateTimeParseException e) { errors.add("Row " + n + ": the date must look like 2026-03-31."); }
            if (date != null && date.isAfter(today)) errors.add("Row " + n + ": the date is in the future.");
            if (date != null && date.isBefore(LocalDate.of(2000, 1, 1))) errors.add("Row " + n + ": the date is before 2000.");
            try { amount = new BigDecimal(cell(f, iAmount).replace(" ", "")); } catch (NumberFormatException e) { errors.add("Row " + n + ": the amount is not a number."); }
            if (amount != null && (amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0)) errors.add("Row " + n + ": the amount must be above 0 and at most 1,000,000,000. Use the type column for money in or out.");
            if (amount != null && amount.scale() > 2) errors.add("Row " + n + ": the amount has more than 2 decimals.");
            String type = "BANK".equals(kind) ? (iType < 0 || cell(f, iType).isBlank() ? "DEBIT" : cell(f, iType).toUpperCase(Locale.ROOT)) : null;
            if (type != null && !type.equals("DEBIT") && !type.equals("CREDIT")) errors.add("Row " + n + ": the type must be DEBIT or CREDIT.");
            String desc = cell(f, iDesc), ref = cell(f, iRef), num = cell(f, iNum);
            if (desc.length() > 300 || ref.length() > 100 || num.length() > 60) errors.add("Row " + n + ": a text is too long.");
            if (errors.size() > before) { if (errors.size() >= MAX_ERRORS) { tooMany = true; break; } continue; }
            rows.add(new Row(n, date, blank(num), amount, type, blank(desc), blank(ref)));
        }
        if (rows.isEmpty() && errors.isEmpty()) errors.add("The file has no rows under the column names.");
        return new Parsed(rows, errors, tooMany);
    }

    private static String cell(List<String> f, int i) { return i < 0 || i >= f.size() ? "" : f.get(i); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }

    public static String commitProblem(Parsed p, String fileName, int alreadyStored) {
        if (fileName == null || fileName.isBlank() || fileName.trim().length() > 200) return "Give the file name (up to 200 characters).";
        if (!p.errors().isEmpty()) return "The file has problems; nothing was imported.";
        if (p.rows().isEmpty()) return "The file has no rows.";
        return alreadyStored + p.rows().size() > MAX_TOTAL_ROWS ? "Imports are limited to " + MAX_TOTAL_ROWS + " rows in all. Remove an older import first." : null;
    }
}
