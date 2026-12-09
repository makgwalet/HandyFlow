package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Rules for journal entry testing: reading a pasted listing and picking entries by the firm's own criteria. Pure, so tested without Spring or a database. No criterion is a standard; the firm chooses which to use. */
public final class JournalRules {

    private JournalRules() {}

    public static final int MAX_LINES = 100_000;

    public record Line(String entryNo, LocalDate postedOn, String accountCode, String description, BigDecimal debit, BigDecimal credit, String postedBy) {}
    public record Parsed(List<Line> lines, List<String> problems) {}
    public record Criteria(boolean weekend, BigDecimal roundMultiple, BigDecimal minAmount, LocalDate onOrAfter, LocalDate onOrBefore, boolean blankDescription,
                           String postedBy, String accountCode, boolean unbalanced, String mode) {}
    public record Hit(String entryNo, LocalDate postedOn, int lines, int matchedLines, BigDecimal debit, BigDecimal credit, String description, List<String> reasons) {}

    /** Reads pasted lines of "entry no, date (YYYY-MM-DD), account, description, debit, credit, posted by" (tab or comma; tabs are safer when descriptions have commas). Any bad line stops the import. */
    public static Parsed parse(String text) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) { problems.add("Paste the journal listing"); return new Parsed(lines, problems); }
        String[] raw = text.split("\\R");
        int n = 0;
        for (int i = 0; i < raw.length && problems.size() < 20; i++) {
            String l = raw[i];
            if (l.isBlank()) continue;
            if (++n > MAX_LINES) { problems.add("Too many lines (" + MAX_LINES + " at most)"); break; }
            String[] p = l.indexOf('\t') >= 0 ? l.split("\t", 7) : l.split(",", 7);
            if (n == 1 && isHeader(p[0])) continue;
            String at = "Line " + (i + 1) + ": ";
            if (p.length < 6) { problems.add(at + "expected entry no, date, account, description, debit, credit and posted by"); continue; }
            String entry = p[0].trim(), acct = p[2].trim(), desc = p[3].trim(), by = p.length > 6 ? p[6].trim() : "";
            if (entry.isEmpty() || entry.length() > 60) { problems.add(at + "the entry number is missing or too long"); continue; }
            LocalDate date;
            try { date = LocalDate.parse(p[1].trim()); } catch (DateTimeParseException e) { problems.add(at + "the date must look like 2026-02-28"); continue; }
            if (acct.isEmpty() || acct.length() > 40) { problems.add(at + "the account is missing or too long"); continue; }
            if (desc.length() > 500) { problems.add(at + "the description is too long (500 characters at most)"); continue; }
            if (by.length() > 100) { problems.add(at + "the name of who posted it is too long"); continue; }
            BigDecimal d = amount(p[4]), c = amount(p[5]);
            if (d == null || c == null) { problems.add(at + "an amount is not a number"); continue; }
            if (d.signum() < 0 || c.signum() < 0) { problems.add(at + "an amount cannot be negative"); continue; }
            lines.add(new Line(entry, date, acct, desc.isEmpty() ? null : desc, d, c, by.isEmpty() ? null : by));
        }
        if (lines.isEmpty() && problems.isEmpty()) problems.add("Paste the journal listing");
        return new Parsed(lines, problems);
    }

    private static BigDecimal amount(String s) {
        String t = s.trim().replace(" ", "");
        if (t.isEmpty()) return BigDecimal.ZERO;
        try { return new BigDecimal(t); } catch (NumberFormatException e) { return null; }
    }

    private static boolean isHeader(String first) {
        String f = first.trim().toLowerCase();
        return f.equals("entry") || f.equals("entry no") || f.equals("journal") || f.equals("journal no");
    }

    public static String importProblem(String label) {
        if (label == null || label.isBlank()) return "Give the journal listing a label";
        if (label.trim().length() > 200) return "The label is too long (200 characters at most)";
        return null;
    }

    private static boolean any(Criteria c) {
        return c.weekend() || c.roundMultiple() != null || c.minAmount() != null || c.onOrAfter() != null || c.onOrBefore() != null || c.blankDescription()
                || notBlank(c.postedBy()) || notBlank(c.accountCode()) || c.unbalanced();
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    public static String criteriaProblem(Criteria c) {
        if (c == null || !any(c)) return "Choose at least one criterion";
        if (c.mode() != null && !"ALL".equals(c.mode()) && !"ANY".equals(c.mode())) return "Choose whether entries must meet all of the criteria or any of them";
        if (c.roundMultiple() != null && c.roundMultiple().signum() <= 0) return "The round amount must be more than zero";
        if (c.minAmount() != null && c.minAmount().signum() < 0) return "The minimum amount cannot be negative";
        if (c.onOrAfter() != null && c.onOrBefore() != null && c.onOrAfter().isAfter(c.onOrBefore())) return "The start of the date range is after its end";
        return null;
    }

    /** Plain-words description of the criteria, kept as the basis of a sample made from the result. */
    public static String describe(Criteria c) {
        List<String> r = reasons(c);
        return String.join("ALL".equals(c.mode()) ? "; and " : "; or ", r);
    }

    private static List<String> reasons(Criteria c) {
        List<String> r = new ArrayList<>();
        if (c.weekend()) r.add("posted on a weekend");
        if (c.roundMultiple() != null) r.add("a round amount (a multiple of " + c.roundMultiple().stripTrailingZeros().toPlainString() + ")");
        if (c.minAmount() != null) r.add("an amount of " + c.minAmount().toPlainString() + " or more");
        if (c.onOrAfter() != null || c.onOrBefore() != null)
            r.add("posted " + (c.onOrAfter() != null ? "on or after " + c.onOrAfter() : "") + (c.onOrAfter() != null && c.onOrBefore() != null ? " and " : "") + (c.onOrBefore() != null ? "on or before " + c.onOrBefore() : ""));
        if (c.blankDescription()) r.add("no description");
        if (notBlank(c.postedBy())) r.add("posted by " + c.postedBy().trim());
        if (notBlank(c.accountCode())) r.add("posted to account " + c.accountCode().trim());
        if (c.unbalanced()) r.add("debits do not equal credits");
        return r;
    }

    private static List<String> lineReasons(Line l, Criteria c) {
        List<String> r = new ArrayList<>();
        BigDecimal amt = l.debit().add(l.credit());
        if (c.weekend() && (l.postedOn().getDayOfWeek() == DayOfWeek.SATURDAY || l.postedOn().getDayOfWeek() == DayOfWeek.SUNDAY)) r.add("posted on a weekend");
        if (c.roundMultiple() != null && amt.signum() > 0 && amt.remainder(c.roundMultiple()).signum() == 0) r.add("a round amount");
        if (c.minAmount() != null && amt.compareTo(c.minAmount()) >= 0) r.add("an amount of " + c.minAmount().toPlainString() + " or more");
        if (c.onOrAfter() != null || c.onOrBefore() != null) {
            boolean in = (c.onOrAfter() == null || !l.postedOn().isBefore(c.onOrAfter())) && (c.onOrBefore() == null || !l.postedOn().isAfter(c.onOrBefore()));
            if (in) r.add("posted in the date range");
        }
        if (c.blankDescription() && l.description() == null) r.add("no description");
        if (notBlank(c.postedBy()) && l.postedBy() != null && l.postedBy().equalsIgnoreCase(c.postedBy().trim())) r.add("posted by " + c.postedBy().trim());
        if (notBlank(c.accountCode()) && l.accountCode().equalsIgnoreCase(c.accountCode().trim())) r.add("posted to account " + c.accountCode().trim());
        return r;
    }

    private static int lineCriteria(Criteria c) {
        int n = 0;
        if (c.weekend()) n++;
        if (c.roundMultiple() != null) n++;
        if (c.minAmount() != null) n++;
        if (c.onOrAfter() != null || c.onOrBefore() != null) n++;
        if (c.blankDescription()) n++;
        if (notBlank(c.postedBy())) n++;
        if (notBlank(c.accountCode())) n++;
        return n;
    }

    /** Entries that meet the criteria, oldest first. In ALL mode a line must meet every line criterion (and an unbalanced entry is required if that is chosen); in ANY mode any one is enough. */
    public static List<Hit> run(List<Line> lines, Criteria c) {
        boolean all = "ALL".equals(c.mode());
        int needed = lineCriteria(c);
        Map<String, List<Line>> byEntry = new LinkedHashMap<>();
        for (Line l : lines) byEntry.computeIfAbsent(l.entryNo().toLowerCase(), k -> new ArrayList<>()).add(l);
        List<Hit> hits = new ArrayList<>();
        for (List<Line> e : byEntry.values()) {
            BigDecimal d = BigDecimal.ZERO, cr = BigDecimal.ZERO;
            for (Line l : e) { d = d.add(l.debit()); cr = cr.add(l.credit()); }
            boolean unbalanced = d.compareTo(cr) != 0;
            int matched = 0;
            Set<String> why = new LinkedHashSet<>();
            for (Line l : e) {
                List<String> r = lineReasons(l, c);
                boolean ok = needed == 0 ? false : all ? r.size() == needed : !r.isEmpty();
                if (ok) { matched++; why.addAll(r); }
            }
            boolean unbalancedOk = !c.unbalanced() || unbalanced;
            boolean lineOk = needed == 0 || matched > 0;
            boolean hit;
            if (all) hit = lineOk && unbalancedOk && (needed > 0 || c.unbalanced());
            else hit = matched > 0 || (c.unbalanced() && unbalanced);
            if (!hit) continue;
            if (c.unbalanced() && unbalanced) why.add("debits do not equal credits");
            Line first = e.get(0);
            String desc = e.stream().map(Line::description).filter(Objects::nonNull).findFirst().orElse(null);
            hits.add(new Hit(first.entryNo(), first.postedOn(), e.size(), matched, d, cr, desc, new ArrayList<>(why)));
        }
        hits.sort(Comparator.comparing(Hit::postedOn).thenComparing(Hit::entryNo));
        return hits;
    }
}
