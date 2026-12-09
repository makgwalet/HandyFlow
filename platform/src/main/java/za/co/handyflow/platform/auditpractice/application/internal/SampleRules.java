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
        if (!"RANDOM".equals(method) && !"SYSTEMATIC".equals(method)) return "Choose random or systematic selection";
        if (population == 0) return "Paste the population to select from";
        if (size < 1) return "The sample size must be at least 1";
        if (size > MAX_ITEMS) return "The sample size is too large (" + MAX_ITEMS + " at most)";
        if (size > population) return "The sample size cannot be more than the population (" + population + ")";
        return null;
    }

    /** Picks the items; the result is in population order. RANDOM draws without replacement; SYSTEMATIC takes every k-th item from a random start. */
    public static List<Line> pick(List<Line> sorted, String method, int size, long seed) {
        int n = sorted.size();
        SplittableRandom rnd = new SplittableRandom(seed);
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
        String m = "RANDOM".equals(method) ? "Random selection of " + size + " from " + population + " (seed " + seed + ")"
                : "Systematic selection of " + size + " from " + population + ", every " + (population / size) + "th item from a random start (seed " + seed + ")";
        return note == null || note.isBlank() ? m : m + ". " + note.trim();
    }

    /** Value of the population: the sum of the amounts, or null when any line has none. */
    public static BigDecimal populationValue(List<Line> lines) {
        BigDecimal v = BigDecimal.ZERO;
        for (Line l : lines) { if (l.amount() == null) return null; v = v.add(l.amount()); }
        return v;
    }
}
