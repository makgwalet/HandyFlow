package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;

/** Rules for judgmental samples. Pure, so tested without Spring or a database. No statistical claim is made: the figures are what was selected and tested. */
public final class SampleRules {

    private SampleRules() {}

    public static final int MAX_ITEMS = 2000;

    public record Line(String ref, String description, BigDecimal amount) {}
    public record Parsed(List<Line> lines, List<String> problems) {}

    public static String sampleProblem(String title, String populationDesc, Integer count, BigDecimal value, String basis) {
        if (title == null || title.isBlank()) return "Give the sample a title";
        if (title.trim().length() > 300) return "The title is too long (300 characters at most)";
        if (populationDesc == null || populationDesc.isBlank()) return "Describe the population the sample is drawn from";
        if (count != null && count < 0) return "The population count cannot be negative";
        if (value != null && value.signum() < 0) return "The population value cannot be negative";
        if (basis == null || basis.isBlank()) return "Record why these items were selected";
        return null;
    }

    public static String openProblem(String sampleStatus) {
        return "OPEN".equals(sampleStatus) ? null : "A completed sample cannot be changed";
    }

    /** Reads pasted lines of "reference, description, amount". The amount is optional; further commas belong to the description. */
    public static Parsed parse(String text) { return parse(text, MAX_ITEMS); }

    public static final int MAX_POPULATION = 50_000;

    public static Parsed parse(String text, int max) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) { problems.add("Paste at least one line"); return new Parsed(lines, problems); }
        String[] raw = text.split("\\R");
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String l = raw[i];
            if (l.isBlank()) continue;
            if (++n > max) { problems.add("Too many lines (" + max + " at most)"); break; }
            String[] p = l.indexOf('\t') >= 0 ? l.split("\t", 3) : l.split(",", 3);
            String ref = p[0].trim();
            if (ref.isEmpty()) { problems.add("Line " + (i + 1) + ": the reference is empty"); continue; }
            if (ref.length() > 200) { problems.add("Line " + (i + 1) + ": the reference is too long"); continue; }
            BigDecimal amount = null;
            if (p.length == 3 && !p[2].isBlank()) {
                try { amount = new BigDecimal(p[2].trim().replace(" ", "")); }
                catch (NumberFormatException e) { problems.add("Line " + (i + 1) + ": the amount is not a number"); continue; }
            }
            lines.add(new Line(ref, p.length >= 2 && !p[1].isBlank() ? p[1].trim() : null, amount));
        }
        return new Parsed(lines, problems);
    }

    /** An exception needs the note; a clean result may carry one. */
    public static String resultProblem(String result, String note) {
        if (!"NO_EXCEPTION".equals(result) && !"EXCEPTION".equals(result) && !"PENDING".equals(result)) return "Choose a result";
        if ("EXCEPTION".equals(result) && (note == null || note.isBlank())) return "Describe the exception";
        if (note != null && note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    /** Completing needs every item tested, at least one item, and the conclusion. */
    public static String completeProblem(String status, int items, int pending, String conclusion) {
        String p = openProblem(status);
        if (p != null) return p;
        if (items == 0) return "Add the items selected before completing the sample";
        if (pending > 0) return "Test every item first (" + pending + " not yet tested)";
        if (conclusion == null || conclusion.isBlank()) return "Record the conclusion";
        if (conclusion.length() > 10_000) return "The conclusion is too long (10 000 characters at most)";
        return null;
    }

    /** Share of the population value the sample covers, in percent to one decimal; null if either figure is missing or the population is nil. */
    public static BigDecimal coveragePercent(BigDecimal sampleValue, BigDecimal populationValue) {
        if (sampleValue == null || populationValue == null || populationValue.signum() == 0) return null;
        return sampleValue.multiply(BigDecimal.valueOf(100)).divide(populationValue, 1, RoundingMode.HALF_UP);
    }

    /** Exceptions as a share of items tested, in percent to one decimal; null when nothing is tested. */
    public static BigDecimal exceptionRate(int exceptions, int tested) {
        if (tested == 0) return null;
        return BigDecimal.valueOf(exceptions * 100L).divide(BigDecimal.valueOf(tested), 1, RoundingMode.HALF_UP);
    }

    // ---- random and systematic selection ----

    /** The population is put in a fixed order first, so the same population, method, size and seed always give the same items, however the list was pasted. */
    public static List<Line> sortedPopulation(List<Line> lines) {
        List<Line> l = new ArrayList<>(lines);
        l.sort(Comparator.comparing((Line x) -> x.ref().toLowerCase()));
        return l;
    }

    public static String duplicateProblem(List<Line> lines) {
        Set<String> seen = new HashSet<>();
        for (Line l : lines) if (!seen.add(l.ref().toLowerCase())) return "The reference " + l.ref() + " appears more than once in the population";
        return null;
    }

    public static String selectProblem(String method, int size, int population) {
        if (!"RANDOM".equals(method) && !"SYSTEMATIC".equals(method) && !"MONETARY_UNIT".equals(method)) return "Choose random, systematic or monetary-unit selection";
        if (population == 0) return "Paste the population to select from";
        if (size < 1) return "The sample size must be at least 1";
        if (size > MAX_ITEMS) return "The sample size is too large (" + MAX_ITEMS + " at most)";
        if (size > population) return "The sample size cannot be more than the population (" + population + ")";
        return null;
    }

    /** High-value selection: every item at or above the threshold, plus a random draw of the stated size from the rest. Needs an amount on every line. */
    public static String highValueProblem(List<Line> lines, BigDecimal threshold, int size) {
        if (threshold == null || threshold.signum() <= 0) return "Enter the threshold: items at or above it are all selected";
        int high = 0;
        for (Line l : lines) {
            if (l.amount() == null) return "High-value selection needs an amount on every line (" + l.ref() + " has none)";
            if (l.amount().compareTo(threshold) >= 0) high++;
        }
        if (size < 0) return "The random sample size cannot be negative";
        int rest = lines.size() - high;
        if (size > rest) return "The random sample cannot be more than the items below the threshold (" + rest + ")";
        if (high + size < 1) return "Nothing would be selected: lower the threshold or ask for a random sample";
        if (high + size > MAX_ITEMS) return "Too many items would be selected (" + (high + size) + "; " + MAX_ITEMS + " at most): raise the threshold";
        return null;
    }

    /** Every item at or above the threshold, plus {@code size} drawn at random without replacement from the rest; the result is in population order. */
    public static List<Line> pickHighValue(List<Line> sorted, BigDecimal threshold, int size, long seed) {
        List<Integer> rest = new ArrayList<>();
        boolean[] take = new boolean[sorted.size()];
        for (int i = 0; i < sorted.size(); i++) {
            if (sorted.get(i).amount().compareTo(threshold) >= 0) take[i] = true; else rest.add(i);
        }
        SplittableRandom rnd = new SplittableRandom(seed);
        for (int i = 0; i < size; i++) {
            int j = i + rnd.nextInt(rest.size() - i);
            int t = rest.get(i); rest.set(i, rest.get(j)); rest.set(j, t);
            take[rest.get(i)] = true;
        }
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < take.length; i++) if (take[i]) out.add(sorted.get(i));
        return out;
    }

    public static String highValueBasis(BigDecimal threshold, int high, int size, int population, long seed, String note) {
        String t = "All " + high + " items at or above " + threshold.stripTrailingZeros().toPlainString() + ", plus a random selection of " + size + " from the " + (population - high) + " below it, from a population of " + population + " (seed " + seed + ")";
        return note == null || note.isBlank() ? t : t + ". " + note.trim();
    }

    /** Monetary-unit selection needs every line to carry an amount above nil, because each currency unit is a chance of selection. */
    public static String monetaryProblem(List<Line> lines) {
        for (Line l : lines) {
            if (l.amount() == null) return "Monetary-unit selection needs an amount on every line (" + l.ref() + " has none)";
            if (l.amount().signum() <= 0) return "Monetary-unit selection needs every amount above nil (" + l.ref() + "); remove or test zero and negative items separately";
        }
        return null;
    }

    /** The selection interval for monetary-unit selection: population value divided by the sample size. */
    public static BigDecimal monetaryInterval(List<Line> lines, int size) {
        BigDecimal total = BigDecimal.ZERO;
        for (Line l : lines) total = total.add(l.amount());
        return total.divide(BigDecimal.valueOf(size), 6, RoundingMode.HALF_UP);
    }

    /** Picks the items; the result is in population order. RANDOM draws without replacement; SYSTEMATIC takes every k-th item from a random start. */
    public static List<Line> pick(List<Line> sorted, String method, int size, long seed) {
        int n = sorted.size();
        SplittableRandom rnd = new SplittableRandom(seed);
        if ("MONETARY_UNIT".equals(method)) return pickMonetary(sorted, size, rnd);
        int[] idx = new int[size];
        if ("SYSTEMATIC".equals(method)) {
            int interval = n / size;
            int start = rnd.nextInt(interval);
            for (int k = 0; k < size; k++) idx[k] = start + k * interval;
        } else {
            int[] all = new int[n];
            for (int i = 0; i < n; i++) all[i] = i;
            for (int i = 0; i < size; i++) {
                int j = i + rnd.nextInt(n - i);
                int t = all[i]; all[i] = all[j]; all[j] = t;
                idx[i] = all[i];
            }
            java.util.Arrays.sort(idx);
        }
        List<Line> out = new ArrayList<>();
        for (int i : idx) out.add(sorted.get(i));
        return out;
    }

    /**
     * Every interval-th currency unit, from a random start inside the first interval, is a hit; the item holding the unit is selected.
     * An item at least as large as the interval is therefore always selected. An item hit more than once is listed once, so fewer items than the size can result.
     */
    private static List<Line> pickMonetary(List<Line> sorted, int size, SplittableRandom rnd) {
        BigDecimal interval = monetaryInterval(sorted, size);
        if (interval.signum() <= 0) interval = new BigDecimal("0.000001");
        BigDecimal start = interval.multiply(BigDecimal.valueOf(rnd.nextLong(1_000_000_000L))).divide(BigDecimal.valueOf(1_000_000_000L), 6, RoundingMode.DOWN);
        List<Line> out = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO;
        int k = 0;
        BigDecimal hit = start.add(BigDecimal.ONE.movePointLeft(6));
        for (Line l : sorted) {
            BigDecimal end = cumulative.add(l.amount());
            boolean selected = false;
            while (k < size && hit.compareTo(end) <= 0) {
                selected = true;
                k++;
                hit = start.add(interval.multiply(BigDecimal.valueOf(k))).add(BigDecimal.ONE.movePointLeft(6));
            }
            if (selected) out.add(l);
            cumulative = end;
        }
        return out;
    }

    /** A fingerprint of the population (its references in fixed order), kept with the sample so the population can be shown to be the same later. */
    public static String populationHash(List<Line> sorted) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (Line l : sorted) { md.update(l.ref().toLowerCase().getBytes(StandardCharsets.UTF_8)); md.update((byte) '\n'); }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String basisText(String method, int size, int population, long seed, String note) {
        if ("MONETARY_UNIT".equals(method)) {
            String t = "Monetary-unit selection of up to " + size + " items from " + population + ": every currency unit at the selection interval from a random start (seed " + seed + "); items at least as large as the interval are always selected";
            return note == null || note.isBlank() ? t : t + ". " + note.trim();
        }
        String m = "RANDOM".equals(method) ? "Random selection of " + size + " from " + population + " (seed " + seed + ")"
                : "Systematic selection of " + size + " from " + population + ", every " + (population / size) + "th item from a random start (seed " + seed + ")";
        return note == null || note.isBlank() ? m : m + ". " + note.trim();
    }

    // ---- stratified selection ----

    public static final int MAX_BANDS = 9;

    /** Reads band boundaries such as "10000, 100000": ascending, above nil, no repeats. Returns null in the list slot when there is a problem; use {@link #bandsProblem}. */
    public static List<BigDecimal> parseBands(String text) {
        List<BigDecimal> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String p : text.split("[,;\\s]+")) {
            if (p.isBlank()) continue;
            try { out.add(new BigDecimal(p.trim())); } catch (NumberFormatException e) { return null; }
        }
        return out;
    }

    public static String bandsProblem(String text) {
        List<BigDecimal> b = parseBands(text);
        if (b == null) return "The band limits must be numbers, separated by commas";
        if (b.isEmpty()) return "Enter at least one band limit, for example 10000, 100000";
        if (b.size() > MAX_BANDS) return "Too many band limits (" + MAX_BANDS + " at most)";
        for (int i = 0; i < b.size(); i++) {
            if (b.get(i).signum() <= 0) return "Band limits must be more than zero";
            if (i > 0 && b.get(i).compareTo(b.get(i - 1)) <= 0) return "Band limits must go up, each more than the one before";
        }
        return null;
    }

    public static List<Integer> parseSizes(String text) {
        List<Integer> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String p : text.split("[,;\\s]+")) {
            if (p.isBlank()) continue;
            try { out.add(Integer.parseInt(p.trim())); } catch (NumberFormatException e) { return null; }
        }
        return out;
    }

    /** Index of the stratum: 0 is below the first limit, the last is at or above the final limit. */
    public static int stratum(BigDecimal amount, List<BigDecimal> bands) {
        int i = 0;
        while (i < bands.size() && amount.compareTo(bands.get(i)) >= 0) i++;
        return i;
    }

    public static int[] stratumCounts(List<Line> lines, List<BigDecimal> bands) {
        int[] c = new int[bands.size() + 1];
        for (Line l : lines) c[stratum(l.amount(), bands)]++;
        return c;
    }

    /** One number to draw per stratum (the strata are the bands plus the top one). Needs an amount on every line; a stratum cannot give more than it holds. */
    public static String stratifiedProblem(List<Line> lines, String bandsText, String sizesText) {
        String bp = bandsProblem(bandsText);
        if (bp != null) return bp;
        List<BigDecimal> bands = parseBands(bandsText);
        List<Integer> sizes = parseSizes(sizesText);
        if (sizes == null) return "The numbers to draw must be whole numbers, separated by commas";
        if (sizes.size() != bands.size() + 1) return "Give " + (bands.size() + 1) + " numbers to draw, one for each stratum (" + bands.size() + " limit" + (bands.size() == 1 ? "" : "s") + " make " + (bands.size() + 1) + " strata)";
        for (Line l : lines) if (l.amount() == null) return "Stratified selection needs an amount on every line (" + l.ref() + " has none)";
        int[] counts = stratumCounts(lines, bands);
        int total = 0;
        for (int i = 0; i < sizes.size(); i++) {
            if (sizes.get(i) < 0) return "The number to draw cannot be negative";
            if (sizes.get(i) > counts[i]) return "Stratum " + (i + 1) + " holds " + counts[i] + " item" + (counts[i] == 1 ? "" : "s") + "; you asked for " + sizes.get(i);
            total += sizes.get(i);
        }
        if (total < 1) return "Nothing would be selected: ask for at least one item";
        if (total > MAX_ITEMS) return "Too many items would be selected (" + total + "; " + MAX_ITEMS + " at most)";
        return null;
    }

    /** From each stratum, the stated number drawn at random without replacement; the result is in population order. */
    public static List<Line> pickStratified(List<Line> sorted, List<BigDecimal> bands, List<Integer> sizes, long seed) {
        List<List<Integer>> by = new ArrayList<>();
        for (int i = 0; i <= bands.size(); i++) by.add(new ArrayList<>());
        for (int i = 0; i < sorted.size(); i++) by.get(stratum(sorted.get(i).amount(), bands)).add(i);
        SplittableRandom rnd = new SplittableRandom(seed);
        boolean[] take = new boolean[sorted.size()];
        for (int s = 0; s < by.size(); s++) {
            List<Integer> idx = by.get(s);
            int k = sizes.get(s);
            for (int i = 0; i < k; i++) {
                int j = i + rnd.nextInt(idx.size() - i);
                int t = idx.get(i); idx.set(i, idx.get(j)); idx.set(j, t);
                take[idx.get(i)] = true;
            }
        }
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < take.length; i++) if (take[i]) out.add(sorted.get(i));
        return out;
    }

    public static String stratifiedBasis(List<BigDecimal> bands, List<Integer> sizes, int[] counts, int population, long seed, String note) {
        StringBuilder b = new StringBuilder("Stratified by amount from a population of " + population + " (seed " + seed + "): ");
        for (int i = 0; i <= bands.size(); i++) {
            if (i > 0) b.append("; ");
            String range = i == 0 ? "below " + plain(bands.get(0)) : i == bands.size() ? plain(bands.get(i - 1)) + " and above" : plain(bands.get(i - 1)) + " to below " + plain(bands.get(i));
            b.append(range).append(": ").append(sizes.get(i)).append(" of ").append(counts[i]).append(sizes.get(i) == counts[i] && counts[i] > 0 ? " (all)" : "");
        }
        return note == null || note.isBlank() ? b.toString() : b + ". " + note.trim();
    }

    private static String plain(BigDecimal v) { return v.stripTrailingZeros().toPlainString(); }

    /** Value of the population: the sum of the amounts, or null when any line has none. */
    public static BigDecimal populationValue(List<Line> lines) {
        BigDecimal v = BigDecimal.ZERO;
        for (Line l : lines) { if (l.amount() == null) return null; v = v.add(l.amount()); }
        return v;
    }
}
