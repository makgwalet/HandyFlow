package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Reads a bank statement CSV and matches money in to leases. Pure: no database (PR-9). */
public final class BankStatement {
    private BankStatement() {}

    public record Line(int lineNo, LocalDate date, String description, String reference, BigDecimal amount) {}
    public record Parsed(List<Line> lines, List<String> problems) {}
    public record Candidate(UUID leaseId, String lessee, String unit, BigDecimal rent, BigDecimal owing) {}
    public record Match(UUID leaseId, String confidence) {}

    private static final DateTimeFormatter[] DATES = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd"), DateTimeFormatter.ofPattern("dd/MM/yyyy"), DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"), DateTimeFormatter.ofPattern("yyyyMMdd"), DateTimeFormatter.ofPattern("d/M/yyyy")};

    // ── reading ───────────────────────────────────────────────────────────────

    public static Parsed parse(String csv) {
        List<Line> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (csv == null || csv.isBlank()) { problems.add("The file is empty."); return new Parsed(out, problems); }
        List<List<String>> rows = rows(csv.replace("\uFEFF", ""));
        int h = -1;
        Map<String, Integer> col = new HashMap<>();
        for (int i = 0; i < rows.size() && i < 15 && h < 0; i++) {
            Map<String, Integer> c = header(rows.get(i));
            if (c.containsKey("date") && (c.containsKey("amount") || c.containsKey("credit"))) { h = i; col = c; }
        }
        if (h < 0) { problems.add("Could not find a header row with a Date column and an Amount (or Credit) column."); return new Parsed(out, problems); }
        for (int i = h + 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            if (r.stream().allMatch(String::isBlank)) continue;
            int lineNo = i + 1;
            try {
                LocalDate d = date(cell(r, col.get("date")));
                BigDecimal amt;
                if (col.containsKey("amount")) amt = amount(cell(r, col.get("amount")));
                else {
                    BigDecimal cr = amount(cell(r, col.get("credit")));
                    BigDecimal db = col.containsKey("debit") ? amount(cell(r, col.get("debit"))) : BigDecimal.ZERO;
                    amt = cr.abs().subtract(db.abs());
                }
                String desc = cell(r, col.get("description")), ref = cell(r, col.get("reference"));
                out.add(new Line(lineNo, d, cut(desc, 300), cut(ref, 200), amt));
            } catch (IllegalArgumentException e) {
                problems.add("Line " + lineNo + ": " + e.getMessage());
            }
        }
        if (out.isEmpty() && problems.isEmpty()) problems.add("No transactions found.");
        return new Parsed(out, problems);
    }

    private static Map<String, Integer> header(List<String> r) {
        Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < r.size(); i++) {
            String s = r.get(i).trim().toLowerCase().replaceAll("[^a-z ]", "").trim();
            if (s.equals("date") || s.equals("transaction date") || s.equals("posting date")) m.putIfAbsent("date", i);
            else if (s.equals("amount") || s.equals("transaction amount")) m.putIfAbsent("amount", i);
            else if (s.equals("credit") || s.equals("money in") || s.equals("credits") || s.equals("deposit")) m.putIfAbsent("credit", i);
            else if (s.equals("debit") || s.equals("money out") || s.equals("debits") || s.equals("withdrawal")) m.putIfAbsent("debit", i);
            else if (s.equals("description") || s.equals("details") || s.equals("narrative") || s.equals("transaction description")) m.putIfAbsent("description", i);
            else if (s.equals("reference") || s.equals("ref") || s.equals("beneficiary reference") || s.equals("payment reference")) m.putIfAbsent("reference", i);
        }
        return m;
    }

    private static String cell(List<String> r, Integer i) { return i == null || i >= r.size() ? "" : r.get(i).trim(); }
    private static String cut(String s, int n) { return s.length() > n ? s.substring(0, n) : s; }

    static LocalDate date(String s) {
        String t = s.trim();
        for (DateTimeFormatter f : DATES) { try { return LocalDate.parse(t, f); } catch (DateTimeParseException ignored) { /* try next */ } }
        throw new IllegalArgumentException("Cannot read the date '" + s + "'");
    }

    /** 1,234.50  1 234,50  R1234.5  (123.00) -45 : all read; blank is zero. */
    static BigDecimal amount(String s) {
        String t = s == null ? "" : s.trim().replace("R", "").replace("r", "").replace("\u00A0", "").replace(" ", "");
        if (t.isEmpty()) return BigDecimal.ZERO;
        boolean neg = t.startsWith("(") && t.endsWith(")") || t.startsWith("-") || t.endsWith("-") || t.toUpperCase().endsWith("DR");
        t = t.replaceAll("[()\\-]|(?i)DR|(?i)CR", "");
        int lc = t.lastIndexOf(','), ld = t.lastIndexOf('.');
        if (lc >= 0 && ld >= 0) t = lc > ld ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
        else if (lc >= 0) t = t.length() - lc - 1 <= 2 ? t.replace(',', '.') : t.replace(",", "");
        try { BigDecimal v = new BigDecimal(t).setScale(2, java.math.RoundingMode.HALF_UP); return neg ? v.negate() : v; }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Cannot read the amount '" + s + "'"); }
    }

    /** Comma or semicolon separated, double quotes, quotes doubled inside. */
    static List<List<String>> rows(String csv) {
        String first = csv.lines().findFirst().orElse("");
        char sep = count(first, ';') > count(first, ',') ? ';' : ',';
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        boolean q = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (q) {
                if (c == '"') { if (i + 1 < csv.length() && csv.charAt(i + 1) == '"') { sb.append('"'); i++; } else q = false; }
                else sb.append(c);
            } else if (c == '"') q = true;
            else if (c == sep) { row.add(sb.toString()); sb.setLength(0); }
            else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                row.add(sb.toString()); sb.setLength(0); rows.add(row); row = new ArrayList<>();
            } else sb.append(c);
        }
        if (sb.length() > 0 || !row.isEmpty()) { row.add(sb.toString()); rows.add(row); }
        return rows;
    }

    private static long count(String s, char c) { return s.chars().filter(x -> x == c).count(); }

    // ── matching ──────────────────────────────────────────────────────────────

    static String norm(String s) { return s == null ? "" : " " + s.toUpperCase().replaceAll("[^A-Z0-9]+", " ").trim() + " "; }

    /**
     * Money in only. Scores each lease: its unit number as a whole word (3), the lessee's full name (3) or a name word of 4+ letters (2),
     * the amount equal to the rent or to what is owing (2). A lease wins with 3 or more and strictly more than the next one.
     * HIGH when the amount also agrees, otherwise MEDIUM.
     */
    public static Match match(Line line, List<Candidate> leases) {
        if (line.amount().signum() <= 0) return null;
        String text = norm(line.description() + " " + line.reference());
        UUID best = null; int bestScore = 0, second = 0; boolean bestAmount = false;
        for (Candidate c : leases) {
            int s = 0;
            String unit = norm(c.unit()).trim();
            if (!unit.isEmpty() && text.contains(" " + unit + " ")) s += 3;
            String name = norm(c.lessee());
            if (name.trim().length() > 3 && text.contains(name)) s += 3;
            else for (String w : name.trim().split(" ")) if (w.length() >= 4 && text.contains(" " + w + " ")) { s += 2; break; }
            boolean amt = line.amount().compareTo(c.rent()) == 0 || (c.owing() != null && c.owing().signum() > 0 && line.amount().compareTo(c.owing()) == 0);
            if (amt) s += 2;
            if (s > bestScore) { second = bestScore; bestScore = s; best = c.leaseId(); bestAmount = amt; }
            else if (s > second) second = s;
        }
        if (best == null || bestScore < 3 || bestScore <= second) return null;
        return new Match(best, bestAmount ? "HIGH" : "MEDIUM");
    }

    /** A stable key for a line so loading the same statement twice adds nothing. {@code nth} counts identical lines within one file. */
    public static String dedupeKey(Line l, int nth) {
        String raw = l.date() + "|" + l.amount().toPlainString() + "|" + norm(l.description()) + "|" + norm(l.reference()) + "|" + nth;
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(h);
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
