package za.co.handyflow.platform.internalaudit.application.internal;

import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.BankIn;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.Candidate;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringRules.JournalIn;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

/** Monitoring rules written by the company (V1147): a few plain conditions, never code. Pure logic. Matches are candidates for a person to look at. */
public final class CustomMonitoringRules {
    private CustomMonitoringRules() {}
    public static final String INVALID_CODE = "INVALID_CUSTOM_RULE";
    public static final int MAX_RULES = 20, MAX_MATCHES = 200;
    public static final Set<String> SOURCES = Set.of("JOURNAL", "BANK_PAYMENT");
    public static final Set<String> SEVERITIES = Set.of("HIGH", "MEDIUM", "LOW");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    public record Rule(UUID id, String name, String source, BigDecimal minAmount, BigDecimal maxAmount, String textContains, boolean weekendOnly, boolean manualOnly, String severity) {}

    /** Null when the rule may be saved. */
    public static String problem(String name, String source, BigDecimal min, BigDecimal max, String text, boolean weekendOnly, boolean manualOnly, String severity) {
        int n = name == null ? 0 : name.trim().length();
        if (n < 3 || n > 80) return "Give the rule a name of 3 to 80 characters.";
        if (source == null || !SOURCES.contains(source)) return "Choose what the rule looks at: JOURNAL or BANK_PAYMENT.";
        if (severity == null || !SEVERITIES.contains(severity)) return "Choose a severity: HIGH, MEDIUM or LOW.";
        if (min != null && (min.signum() <= 0 || min.compareTo(MAX_AMOUNT) > 0)) return "The lowest amount must be above 0 and at most 1,000,000,000.";
        if (max != null && (max.signum() <= 0 || max.compareTo(MAX_AMOUNT) > 0)) return "The highest amount must be above 0 and at most 1,000,000,000.";
        if (min != null && max != null && min.compareTo(max) > 0) return "The lowest amount cannot be above the highest.";
        boolean hasText = text != null && !text.isBlank();
        if (hasText && (text.trim().length() < 2 || text.trim().length() > 100)) return "The words to look for must be 2 to 100 characters.";
        if (min == null && max == null && !hasText && !weekendOnly) return "Add at least one condition: an amount, words to look for, or weekend posting.";
        if (manualOnly && !"JOURNAL".equals(source)) return "Manual-only applies to journals.";
        return null;
    }

    /** Short code stored on each alert the rule raises. */
    public static String code(UUID id) { return "CUSTOM_" + id.toString().substring(0, 8).toUpperCase(); }

    /** The conditions in plain words, for the alert and the list. */
    public static String describe(Rule r) {
        List<String> parts = new ArrayList<>();
        if (r.minAmount() != null && r.maxAmount() != null) parts.add("amount between " + MonitoringRules.money(r.minAmount()) + " and " + MonitoringRules.money(r.maxAmount()));
        else if (r.minAmount() != null) parts.add("amount of at least " + MonitoringRules.money(r.minAmount()));
        else if (r.maxAmount() != null) parts.add("amount of at most " + MonitoringRules.money(r.maxAmount()));
        if (r.textContains() != null && !r.textContains().isBlank()) parts.add("description or reference contains \"" + r.textContains().trim() + "\"");
        if (r.weekendOnly()) parts.add("on a Saturday or Sunday");
        if (r.manualOnly()) parts.add("manual journals only");
        return String.join(", ", parts);
    }

    private static boolean amountOk(Rule r, BigDecimal a) {
        if (a == null) return false;
        return (r.minAmount() == null || a.compareTo(r.minAmount()) >= 0) && (r.maxAmount() == null || a.compareTo(r.maxAmount()) <= 0);
    }

    private static boolean textOk(Rule r, String... fields) {
        if (r.textContains() == null || r.textContains().isBlank()) return true;
        String needle = r.textContains().trim().toLowerCase();
        for (String f : fields) if (f != null && f.toLowerCase().contains(needle)) return true;
        return false;
    }

    private static boolean weekend(LocalDate d) { return d != null && (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY); }

    /** The candidates one rule raises, at most {@link #MAX_MATCHES}; the first one says when there were more. */
    public static List<Candidate> evaluate(Rule r, List<JournalIn> journals, List<BankIn> bank) { return evaluate(r, journals, bank, MAX_MATCHES); }

    public record Sample(String summary, BigDecimal amount, LocalDate occurredOn) {}
    public record Preview(int matches, List<Sample> samples, boolean wouldBeCapped) {}
    public static final int PREVIEW_SAMPLES = 10;

    /** What a rule would find in the data given, without filing anything. */
    public static Preview preview(Rule r, List<JournalIn> journals, List<BankIn> bank) {
        List<Candidate> all = evaluate(r, journals, bank, Integer.MAX_VALUE);
        List<Sample> samples = all.stream().limit(PREVIEW_SAMPLES).map(c -> new Sample(c.summary(), c.amount(), c.occurredOn())).toList();
        return new Preview(all.size(), samples, all.size() > MAX_MATCHES);
    }

    static List<Candidate> evaluate(Rule r, List<JournalIn> journals, List<BankIn> bank, int cap) {
        List<Candidate> out = new ArrayList<>();
        String code = code(r.id()), how = describe(r);
        int total = 0;
        if ("JOURNAL".equals(r.source())) {
            for (JournalIn j : journals) {
                if (!j.live() || (r.manualOnly() && !j.manual())) continue;
                if (!amountOk(r, j.total()) || !textOk(r, j.description(), j.reference())) continue;
                if (r.weekendOnly() && (j.postedAt() == null || !weekend(j.postedAt().atZone(MonitoringRules.SAST).toLocalDate()))) continue;
                total++;
                if (out.size() < cap) {
                    List<UUID> people = java.util.stream.Stream.of(j.createdBy(), j.postedBy()).filter(Objects::nonNull).distinct().toList();
                    out.add(new Candidate(code, r.severity(), "import".equals(j.sourceKey()) ? "IMPORTED_JOURNAL" : "JOURNAL", List.of(j.id()), people, code + ":" + j.id(),
                            r.name().trim() + ": journal " + j.number() + " for " + MonitoringRules.money(j.total()), "Your rule: " + how + ".", j.total(), j.entryDate()));
                }
            }
        } else {
            for (BankIn b : bank) {
                if (!"DEBIT".equals(b.type())) continue;
                if (!amountOk(r, b.amount()) || !textOk(r, b.description(), b.reference())) continue;
                if (r.weekendOnly() && !weekend(b.date())) continue;
                total++;
                if (out.size() < cap)
                    out.add(new Candidate(code, r.severity(), b.account() == null ? "IMPORTED_BANK" : "BANK_TRANSACTION", List.of(b.id()), List.of(), code + ":" + b.id(),
                            r.name().trim() + ": payment of " + MonitoringRules.money(b.amount()) + " on " + b.date(), "Your rule: " + how + ".", b.amount(), b.date()));
            }
        }
        if (total > cap && !out.isEmpty()) {
            Candidate f = out.get(0);
            out.set(0, new Candidate(f.rule(), f.severity(), f.subjectType(), f.subjectIds(), f.involved(), f.fingerprint(), f.summary(),
                    f.detail() + " " + total + " items matched; only the first " + cap + " are filed. Narrow the rule.", f.amount(), f.occurredOn()));
        }
        return out;
    }

    public static List<Candidate> evaluateAll(List<Rule> rules, List<JournalIn> journals, List<BankIn> bank) {
        List<Candidate> out = new ArrayList<>();
        for (Rule r : rules) out.addAll(evaluate(r, journals, bank));
        return out;
    }
}
