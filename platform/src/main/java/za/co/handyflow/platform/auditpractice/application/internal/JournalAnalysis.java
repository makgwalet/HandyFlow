package za.co.handyflow.platform.auditpractice.application.internal;

import za.co.handyflow.platform.auditpractice.application.internal.JournalRules.Line;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whole-listing analysis of a journal listing: first-digit pattern, possible duplicates, gaps in entry numbers.
 * Pure. These only point at things to look at. No result says an entry is wrong, and no threshold here is a standard.
 */
public final class JournalAnalysis {

    private JournalAnalysis() {}

    /** Below this many amounts the first-digit pattern moves a lot by chance alone; the screen says so. The figure is this product's caution, not a standard. */
    public static final int FEW_AMOUNTS = 300;
    public static final int MAX_GROUPS = 100;
    public static final int MAX_ENTRIES_PER_GROUP = 10;
    public static final int MAX_GAP_RANGES = 20;
    public static final int MAX_WINDOW_DAYS = 31;

    public record Digit(int digit, int count, double observedPct, double expectedPct, double diffPoints) {}
    public record Benford(int amounts, List<Digit> digits, double meanAbsDeviationPoints, boolean fewAmounts) {}
    public record Dup(String accountCode, String side, BigDecimal amount, LocalDate from, LocalDate to, int lines, List<String> entries, boolean moreEntries) {}
    public record Dups(int windowDays, int groups, List<Dup> shown, boolean truncated) {}
    public record Gap(String prefix, long from, long to, int present, long missing, List<String> missingRanges, boolean moreRanges) {}
    public record Result(Benford benford, Dups duplicates, List<Gap> gaps, String note) {}

    public static final String NOTE = "These pick out things to look at. A first-digit pattern that differs, two like entries or a missing number can all have ordinary causes, and the listing may be a subset of the ledger.";

    public static String windowProblem(Integer days) {
        if (days != null && (days < 0 || days > MAX_WINDOW_DAYS)) return "The window for duplicates is 0 to " + MAX_WINDOW_DAYS + " days";
        return null;
    }

    public static Result analyse(List<Line> lines, int windowDays) {
        return new Result(benford(lines), duplicates(lines, windowDays), gaps(lines), NOTE);
    }

    /** First significant digit of each non-zero line amount (the larger of debit and credit on the line). */
    public static Benford benford(List<Line> lines) {
        int[] c = new int[10];
        int n = 0;
        for (Line l : lines) {
            BigDecimal a = l.debit().max(l.credit());
            int d = firstDigit(a);
            if (d > 0) { c[d]++; n++; }
        }
        List<Digit> out = new ArrayList<>();
        double sum = 0;
        for (int d = 1; d <= 9; d++) {
            double exp = Math.log10(1.0 + 1.0 / d) * 100.0;
            double obs = n == 0 ? 0 : c[d] * 100.0 / n;
            double diff = obs - exp;
            sum += Math.abs(diff);
            out.add(new Digit(d, c[d], round(obs), round(exp), round(diff)));
        }
        return new Benford(n, out, round(sum / 9.0), n < FEW_AMOUNTS);
    }

    static int firstDigit(BigDecimal a) {
        if (a == null || a.signum() <= 0) return 0;
        String s = a.stripTrailingZeros().unscaledValue().toString();
        return s.charAt(0) - '0';
    }

    private static double round(double v) { return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).doubleValue(); }

    /** Lines on the same account, same side and same amount, in different entries, whose dates are within the window of the next one. */
    public static Dups duplicates(List<Line> lines, int windowDays) {
        int w = Math.max(0, Math.min(MAX_WINDOW_DAYS, windowDays));
        Map<String, List<Line>> by = new LinkedHashMap<>();
        for (Line l : lines) {
            boolean debit = l.debit().signum() > 0;
            BigDecimal amt = debit ? l.debit() : l.credit();
            if (amt.signum() <= 0) continue;
            by.computeIfAbsent(l.accountCode().toLowerCase() + "|" + (debit ? "D" : "C") + "|" + amt.stripTrailingZeros().toPlainString(), k -> new ArrayList<>()).add(l);
        }
        List<Dup> found = new ArrayList<>();
        for (List<Line> g : by.values()) {
            if (g.size() < 2) continue;
            g.sort(Comparator.comparing(Line::postedOn).thenComparing(Line::entryNo));
            List<Line> cur = new ArrayList<>();
            for (Line l : g) {
                if (!cur.isEmpty() && ChronoUnit.DAYS.between(cur.get(cur.size() - 1).postedOn(), l.postedOn()) > w) { flush(cur, found); cur = new ArrayList<>(); }
                cur.add(l);
            }
            flush(cur, found);
        }
        found.sort(Comparator.comparing(Dup::amount).reversed().thenComparing(Dup::from).thenComparing(Dup::accountCode));
        boolean trunc = found.size() > MAX_GROUPS;
        return new Dups(w, found.size(), new ArrayList<>(trunc ? found.subList(0, MAX_GROUPS) : found), trunc);
    }

    private static void flush(List<Line> cur, List<Dup> out) {
        Set<String> entries = new LinkedHashSet<>();
        for (Line l : cur) entries.add(l.entryNo());
        if (entries.size() < 2) return;
        Line f = cur.get(0);
        boolean debit = f.debit().signum() > 0;
        List<String> list = new ArrayList<>(entries);
        boolean more = list.size() > MAX_ENTRIES_PER_GROUP;
        out.add(new Dup(f.accountCode(), debit ? "Debit" : "Credit", debit ? f.debit() : f.credit(), f.postedOn(), cur.get(cur.size() - 1).postedOn(), cur.size(),
                more ? list.subList(0, MAX_ENTRIES_PER_GROUP) : list, more));
    }

    private static final Pattern NUM = Pattern.compile("^(\\D*)(\\d{1,12})$");

    /** Missing numbers between the lowest and highest entry number, for entry numbers that are a fixed prefix then digits. Prefixes with fewer than two entries are skipped. */
    public static List<Gap> gaps(List<Line> lines) {
        Map<String, TreeSet<Long>> by = new TreeMap<>();
        for (Line l : lines) {
            Matcher m = NUM.matcher(l.entryNo().trim());
            if (m.matches()) by.computeIfAbsent(m.group(1), k -> new TreeSet<>()).add(Long.parseLong(m.group(2)));
        }
        List<Gap> out = new ArrayList<>();
        for (var e : by.entrySet()) {
            TreeSet<Long> s = e.getValue();
            if (s.size() < 2) continue;
            long lo = s.first(), hi = s.last();
            long missing = (hi - lo + 1) - s.size();
            if (missing == 0) continue;
            List<String> ranges = new ArrayList<>();
            boolean more = false;
            long prev = lo;
            for (long v : s.tailSet(lo, false)) {
                if (v > prev + 1) {
                    if (ranges.size() >= MAX_GAP_RANGES) { more = true; break; }
                    long a = prev + 1, b = v - 1;
                    ranges.add(a == b ? e.getKey() + a : e.getKey() + a + " to " + e.getKey() + b);
                }
                prev = v;
            }
            out.add(new Gap(e.getKey(), lo, hi, s.size(), missing, ranges, more));
        }
        out.sort(Comparator.comparingLong(Gap::missing).reversed().thenComparing(Gap::prefix));
        return out;
    }
}
