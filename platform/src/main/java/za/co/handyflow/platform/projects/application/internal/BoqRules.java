package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reads a bill of quantities pasted or uploaded as text (CSV, semicolon or tab separated, as exported from Excel) into contract lines.
 * Columns are found from the header row (item/ref, description, qty, unit, rate, amount/total); without a header the order is
 * description, amount. Rows with no amount are section headings and are skipped. Free of Spring, tested alone.
 */
public final class BoqRules {

    private BoqRules() {}

    public static final int MAX_ROWS = 500;

    public record Row(int sourceLine, String description, BigDecimal amount) {}

    public record Result(List<Row> rows, List<String> problems, int skippedHeadings) {}

    public static Result parse(String text) {
        List<Row> rows = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int skipped = 0;
        if (text == null || text.isBlank()) return new Result(rows, List.of("Nothing to import"), 0);
        String[] lines = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        char sep = separator(lines);
        int ref = -1, desc = -1, qty = -1, rate = -1, amount = -1;
        boolean headerSeen = false;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isBlank()) continue;
            List<String> cells = split(lines[i], sep);
            if (!headerSeen) {
                headerSeen = true;
                int[] h = header(cells);
                if (h != null) { ref = h[0]; desc = h[1]; qty = h[2]; rate = h[3]; amount = h[4]; continue; }
                if (cells.size() >= 3 && parseNumber(cells.get(cells.size() - 1)) != null) { desc = cells.size() - 2; amount = cells.size() - 1; ref = desc > 0 ? 0 : -1; }
                else { desc = 0; amount = 1; }
            }
            String d = cell(cells, desc);
            String r = cell(cells, ref);
            String full = (r.isBlank() ? d : (d.isBlank() ? r : r + " " + d)).trim();
            BigDecimal a = parseNumber(cell(cells, amount));
            if (a == null && qty >= 0 && rate >= 0) {
                BigDecimal q = parseNumber(cell(cells, qty)), rt = parseNumber(cell(cells, rate));
                if (q != null && rt != null) a = q.multiply(rt).setScale(2, RoundingMode.HALF_UP);
            }
            if (a == null) { if (!full.isBlank()) skipped++; continue; }
            if (full.isBlank()) { problems.add("Line " + (i + 1) + ": an amount without a description"); continue; }
            if (a.signum() < 0) { problems.add("Line " + (i + 1) + ": the amount is below zero"); continue; }
            if (full.length() > 300) full = full.substring(0, 300);
            rows.add(new Row(i + 1, full, a.setScale(2, RoundingMode.HALF_UP)));
        }
        if (rows.isEmpty() && problems.isEmpty()) problems.add("No lines with an amount were found");
        if (rows.size() > MAX_ROWS) problems.add("More than " + MAX_ROWS + " lines: import in parts");
        return new Result(rows, problems, skipped);
    }

    /** Returns {ref, description, qty, rate, amount} column indexes, or null when the first row is not a header. */
    private static int[] header(List<String> cells) {
        int ref = -1, desc = -1, qty = -1, rate = -1, amount = -1;
        for (int i = 0; i < cells.size(); i++) {
            String h = cells.get(i).trim().toLowerCase(Locale.ROOT);
            if (h.matches("(item|ref|reference|item no\\.?|item number|no\\.?|code)")) ref = i;
            else if (h.matches("(description|desc\\.?|details|work item|item description)")) desc = i;
            else if (h.matches("(qty|quantity)")) qty = i;
            else if (h.matches("(rate|unit rate|price|unit price)")) rate = i;
            else if (h.matches("(amount|total|line total|value|extension|sum)")) amount = i;
        }
        if (desc < 0 || (amount < 0 && !(qty >= 0 && rate >= 0))) return null;
        return new int[]{ref, desc, qty, rate, amount};
    }

    private static final Pattern DECIMAL_COMMA = Pattern.compile(".*,\\d{1,2}$");

    /** Reads "R 1 234,50", "1,234.50", "1234.5"; null when it is not a number. Negative in minus or brackets. */
    public static BigDecimal parseNumber(String raw) {
        if (raw == null) return null;
        String s = raw.replace(" ", "").replace(" ", "").replace("R", "").replace("r", "").trim();
        if (s.isEmpty()) return null;
        boolean neg = false;
        if (s.startsWith("(") && s.endsWith(")")) { neg = true; s = s.substring(1, s.length() - 1); }
        if (s.startsWith("-")) { neg = true; s = s.substring(1); }
        if (!s.matches("[0-9.,]+")) return null;
        if (s.contains(",") && s.contains(".")) {
            if (s.lastIndexOf(',') > s.lastIndexOf('.')) s = s.replace(".", "").replace(",", ".");
            else s = s.replace(",", "");
        } else if (s.contains(",")) {
            s = DECIMAL_COMMA.matcher(s).matches() && s.indexOf(',') == s.lastIndexOf(',') ? s.replace(",", ".") : s.replace(",", "");
        } else if (s.indexOf('.') != s.lastIndexOf('.')) {
            s = s.replace(".", "");
        }
        try { BigDecimal v = new BigDecimal(s); return neg ? v.negate() : v; } catch (NumberFormatException e) { return null; }
    }

    private static char separator(String[] lines) {
        for (String l : lines) {
            if (l.isBlank()) continue;
            if (l.indexOf('\t') >= 0) return '\t';
            if (l.indexOf(';') >= 0) return ';';
            return ',';
        }
        return ',';
    }

    /** Splits one line, honouring double quotes. */
    static List<String> split(String line, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted) {
                if (ch == '"') { if (i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; } else quoted = false; }
                else cur.append(ch);
            } else if (ch == '"') quoted = true;
            else if (ch == sep) { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(ch);
        }
        out.add(cur.toString());
        return out;
    }

    private static String cell(List<String> cells, int i) { return i >= 0 && i < cells.size() ? cells.get(i).trim() : ""; }
}
