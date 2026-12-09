package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/** Rules for trial balance snapshots and the lead schedule built from them. Pure, so tested without Spring or a database. Balances are debit minus credit. */
public final class TrialBalanceRules {

    private TrialBalanceRules() {}

    public static final int MAX_LINES = 5000;

    public record Line(String code, String name, BigDecimal debit, BigDecimal credit) {}
    public record Parsed(List<Line> lines, List<String> problems) {}
    public record Mapped(String code, String name, String caption, boolean inScope) {}
    public record Bal(String code, String name, BigDecimal balance) {}
    public record LeadRow(String caption, int accounts, int inScopeAccounts, BigDecimal current, BigDecimal prior, BigDecimal change, BigDecimal changePercent, int withoutBalance) {}
    public record Unmapped(String code, String name, BigDecimal current, BigDecimal prior) {}
    public record Lead(List<LeadRow> rows, List<Unmapped> unmapped) {}

    public static String snapshotProblem(String label, String kind, LocalDate periodEnd) {
        if (label == null || label.isBlank()) return "Give the trial balance a label";
        if (label.trim().length() > 200) return "The label is too long (200 characters at most)";
        if (!"CURRENT".equals(kind) && !"PRIOR".equals(kind)) return "Choose current year or prior year";
        if (periodEnd == null) return "Enter the period end date";
        return null;
    }

    /** Reads pasted lines of "code, name, debit, credit" (tab or comma). A blank amount is nil. A first line that looks like a header is skipped. Any bad line is reported and the import stops: a trial balance must be whole. */
    public static Parsed parse(String text) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) { problems.add("Paste the trial balance"); return new Parsed(lines, problems); }
        String[] raw = text.split("\\R");
        Set<String> seen = new HashSet<>();
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String l = raw[i];
            if (l.isBlank()) continue;
            if (++n > MAX_LINES) { problems.add("Too many lines (" + MAX_LINES + " at most)"); break; }
            String[] p = l.indexOf('\t') >= 0 ? l.split("\t", 4) : l.split(",", 4);
            if (n == 1 && isHeader(p[0])) continue;
            if (p.length < 4) { problems.add("Line " + (i + 1) + ": expected code, name, debit and credit"); continue; }
            String code = p[0].trim(), name = p[1].trim();
            if (code.isEmpty() || code.length() > 40) { problems.add("Line " + (i + 1) + ": the account code is missing or too long"); continue; }
            if (name.isEmpty() || name.length() > 200) { problems.add("Line " + (i + 1) + ": the account name is missing or too long"); continue; }
            BigDecimal d = amount(p[2]), c = amount(p[3]);
            if (d == null || c == null) { problems.add("Line " + (i + 1) + ": an amount is not a number"); continue; }
            if (!seen.add(code.toLowerCase())) { problems.add("Line " + (i + 1) + ": the account " + code + " appears more than once"); continue; }
            lines.add(new Line(code, name, d, c));
        }
        if (lines.isEmpty() && problems.isEmpty()) problems.add("Paste the trial balance");
        return new Parsed(lines, problems);
    }

    private static BigDecimal amount(String s) {
        String t = s.trim().replace(" ", "");
        if (t.isEmpty()) return BigDecimal.ZERO;
        try { return new BigDecimal(t); } catch (NumberFormatException e) { return null; }
    }

    private static boolean isHeader(String first) {
        String f = first.trim().toLowerCase();
        return f.equals("code") || f.equals("account code") || f.equals("account");
    }

    public static BigDecimal totalDebit(List<Line> lines) { return lines.stream().map(Line::debit).reduce(BigDecimal.ZERO, BigDecimal::add); }
    public static BigDecimal totalCredit(List<Line> lines) { return lines.stream().map(Line::credit).reduce(BigDecimal.ZERO, BigDecimal::add); }

    /** Debits less credits; nil when the trial balance balances. */
    public static BigDecimal difference(BigDecimal debit, BigDecimal credit) { return debit.subtract(credit); }

    /** Lead schedule: the balances of the latest current and prior snapshots grouped by the statement line in the account map. A null list means there is no such snapshot. */
    public static Lead lead(List<Mapped> map, List<Bal> current, List<Bal> prior) {
        Map<String, BigDecimal> c = index(current), p = index(prior);
        Map<String, List<Mapped>> byCaption = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> mappedCodes = new HashSet<>();
        for (Mapped m : map) { byCaption.computeIfAbsent(m.caption(), k -> new ArrayList<>()).add(m); mappedCodes.add(m.code().toLowerCase()); }
        List<LeadRow> rows = new ArrayList<>();
        for (Map.Entry<String, List<Mapped>> e : byCaption.entrySet()) {
            BigDecimal cur = current == null ? null : BigDecimal.ZERO, pri = prior == null ? null : BigDecimal.ZERO;
            int inScope = 0, without = 0;
            for (Mapped m : e.getValue()) {
                String k = m.code().toLowerCase();
                if (m.inScope()) inScope++;
                if (current != null) { if (!c.containsKey(k)) without++; else cur = cur.add(c.get(k)); }
                if (prior != null && p.containsKey(k)) pri = pri.add(p.get(k));
            }
            BigDecimal change = cur != null && pri != null ? cur.subtract(pri) : null;
            rows.add(new LeadRow(e.getValue().get(0).caption(), e.getValue().size(), inScope, cur, pri, change, percent(change, pri), without));
        }
        Map<String, Unmapped> un = new TreeMap<>();
        collect(un, current, mappedCodes, true);
        collect(un, prior, mappedCodes, false);
        return new Lead(rows, new ArrayList<>(un.values()));
    }

    private static void collect(Map<String, Unmapped> out, List<Bal> bals, Set<String> mapped, boolean isCurrent) {
        if (bals == null) return;
        for (Bal b : bals) {
            String k = b.code().toLowerCase();
            if (mapped.contains(k)) continue;
            Unmapped u = out.get(k);
            BigDecimal cur = u == null ? null : u.current(), pri = u == null ? null : u.prior();
            if (isCurrent) cur = b.balance(); else pri = b.balance();
            out.put(k, new Unmapped(b.code(), u != null ? u.name() : b.name(), cur, pri));
        }
    }

    private static Map<String, BigDecimal> index(List<Bal> bals) {
        Map<String, BigDecimal> m = new HashMap<>();
        if (bals != null) for (Bal b : bals) m.put(b.code().toLowerCase(), b.balance());
        return m;
    }

    /** Change as a share of the prior balance, to one decimal; null when there is no prior balance to compare with. */
    public static BigDecimal percent(BigDecimal change, BigDecimal prior) {
        if (change == null || prior == null || prior.signum() == 0) return null;
        return change.multiply(BigDecimal.valueOf(100)).divide(prior.abs(), 1, RoundingMode.HALF_UP);
    }
}
