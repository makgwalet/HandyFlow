package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Draft financial statements worked out from the lead schedule and the firm's layout. Pure, so tested without Spring or a database.
 * Balances come in as debit minus credit; assets and expenses are shown as they are, and liabilities, equity and income with the sign turned. A draft for the firm to complete: it holds no notes, policies or disclosures.
 */
public final class StatementRules {

    private StatementRules() {}

    public static final Set<String> CLASSES = Set.of("ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE");

    public record Def(String caption, String cls, String section, int sortOrder, String tagElement) {}
    public record Pair(BigDecimal current, BigDecimal prior) {}
    public record Item(String caption, BigDecimal current, BigDecimal prior, String tagElement) {}
    public record Section(String label, String cls, List<Item> items, Pair total) {}
    public record Totals(Pair assets, Pair liabilities, Pair equity, Pair result, Pair equityAndLiabilities, Pair difference, Pair income, Pair expenses) {}
    public record Draft(boolean hasCurrent, boolean hasPrior, LocalDate currentPeriodEnd, LocalDate priorPeriodEnd, List<Section> position, List<Section> profit, Totals totals, List<String> unclassified) {}

    public static String defProblem(String caption, String cls, String section, Integer sortOrder) { return defProblem(caption, cls, section, sortOrder, null); }

    /** The tag element is the taxonomy element name the firm copies from the filing taxonomy, for example ifrs-full:Cash; it is kept as the firm typed it. */
    public static String defProblem(String caption, String cls, String section, Integer sortOrder, String tagElement) {
        if (caption == null || caption.isBlank()) return "Give the statement line (the same caption used in the account map)";
        if (caption.trim().length() > 200) return "The caption is too long (200 characters at most)";
        if (cls == null || !CLASSES.contains(cls)) return "Choose whether the line is an asset, liability, equity, income or expense";
        if (section == null || section.isBlank()) return "Give the heading it sits under, for example Current assets";
        if (section.trim().length() > 120) return "The heading is too long (120 characters at most)";
        if (sortOrder != null && (sortOrder < 0 || sortOrder > 9999)) return "The order must be between 0 and 9999";
        if (tagElement != null && !tagElement.isBlank() && !tagElement.trim().matches("[A-Za-z][A-Za-z0-9_.-]*:[A-Za-z_][A-Za-z0-9_.-]*")) return "A taxonomy element looks like prefix:ElementName, as it appears in the taxonomy";
        return null;
    }

    public static boolean isPosition(String cls) { return "ASSET".equals(cls) || "LIABILITY".equals(cls) || "EQUITY".equals(cls); }

    private static int sign(String cls) { return "ASSET".equals(cls) || "EXPENSE".equals(cls) ? 1 : -1; }

    private static BigDecimal add(BigDecimal a, BigDecimal b) { return a.add(b == null ? BigDecimal.ZERO : b); }

    /** Builds the draft. A year with no trial balance shows no figures (nulls), not zeros. */
    public static Draft build(List<TrialBalanceRules.LeadRow> lead, List<Def> defs, boolean hasCurrent, boolean hasPrior) { return build(lead, defs, hasCurrent, hasPrior, null, null); }

    public static Draft build(List<TrialBalanceRules.LeadRow> lead, List<Def> defs, boolean hasCurrent, boolean hasPrior, LocalDate currentEnd, LocalDate priorEnd) {
        Map<String, Def> byCaption = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Def d : defs) byCaption.put(d.caption().trim(), d);
        List<String> unclassified = new ArrayList<>();
        Map<String, List<Item>> items = new LinkedHashMap<>();
        Map<String, Def> sectionDef = new LinkedHashMap<>();
        Map<String, BigDecimal[]> byClass = new LinkedHashMap<>();
        for (String c : CLASSES) byClass.put(c, new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
        List<TrialBalanceRules.LeadRow> rows = new ArrayList<>(lead);
        rows.sort(Comparator.comparing((TrialBalanceRules.LeadRow r) -> orderOf(byCaption, r.caption())).thenComparing(r -> r.caption().toLowerCase()));
        for (TrialBalanceRules.LeadRow r : rows) {
            Def d = byCaption.get(r.caption().trim());
            if (d == null) {
                boolean has = (r.current() != null && r.current().signum() != 0) || (r.prior() != null && r.prior().signum() != 0);
                if (has) unclassified.add(r.caption());
                continue;
            }
            int s = sign(d.cls());
            BigDecimal cur = hasCurrent && r.current() != null ? r.current().multiply(BigDecimal.valueOf(s)) : (hasCurrent ? BigDecimal.ZERO : null);
            BigDecimal pri = hasPrior && r.prior() != null ? r.prior().multiply(BigDecimal.valueOf(s)) : (hasPrior ? BigDecimal.ZERO : null);
            String key = d.cls() + "|" + d.section().trim().toLowerCase();
            items.computeIfAbsent(key, k -> new ArrayList<>()).add(new Item(r.caption(), cur, pri, d.tagElement()));
            sectionDef.putIfAbsent(key, d);
            BigDecimal[] t = byClass.get(d.cls());
            t[0] = add(t[0], cur);
            t[1] = add(t[1], pri);
        }
        List<Section> position = new ArrayList<>(), profit = new ArrayList<>();
        List<String> keys = new ArrayList<>(items.keySet());
        keys.sort(Comparator.comparingInt((String k) -> classRank(sectionDef.get(k).cls())).thenComparingInt(k -> minOrder(items.get(k), byCaption)).thenComparing(k -> k));
        for (String k : keys) {
            Def d = sectionDef.get(k);
            BigDecimal c = hasCurrent ? BigDecimal.ZERO : null, p = hasPrior ? BigDecimal.ZERO : null;
            for (Item i : items.get(k)) { if (hasCurrent) c = add(c, i.current()); if (hasPrior) p = add(p, i.prior()); }
            Section sec = new Section(d.section().trim(), d.cls(), items.get(k), new Pair(c, p));
            (isPosition(d.cls()) ? position : profit).add(sec);
        }
        Pair assets = pair(byClass.get("ASSET"), hasCurrent, hasPrior), liabilities = pair(byClass.get("LIABILITY"), hasCurrent, hasPrior), equity = pair(byClass.get("EQUITY"), hasCurrent, hasPrior);
        Pair income = pair(byClass.get("INCOME"), hasCurrent, hasPrior), expenses = pair(byClass.get("EXPENSE"), hasCurrent, hasPrior);
        Pair result = new Pair(sub(income.current(), expenses.current()), sub(income.prior(), expenses.prior()));
        Pair el = new Pair(sum(liabilities.current(), equity.current(), result.current()), sum(liabilities.prior(), equity.prior(), result.prior()));
        Pair diff = new Pair(sub(assets.current(), el.current()), sub(assets.prior(), el.prior()));
        return new Draft(hasCurrent, hasPrior, currentEnd, priorEnd, position, profit, new Totals(assets, liabilities, equity, result, el, diff, income, expenses), unclassified);
    }

    private static Pair pair(BigDecimal[] t, boolean hc, boolean hp) { return new Pair(hc ? t[0] : null, hp ? t[1] : null); }
    private static BigDecimal sub(BigDecimal a, BigDecimal b) { return a == null || b == null ? null : a.subtract(b); }
    private static BigDecimal sum(BigDecimal... v) { BigDecimal t = BigDecimal.ZERO; for (BigDecimal x : v) { if (x == null) return null; t = t.add(x); } return t; }
    private static int orderOf(Map<String, Def> m, String caption) { Def d = m.get(caption.trim()); return d == null ? Integer.MAX_VALUE : d.sortOrder(); }
    private static int minOrder(List<Item> it, Map<String, Def> m) { int o = Integer.MAX_VALUE; for (Item i : it) o = Math.min(o, orderOf(m, i.caption())); return o; }
    private static int classRank(String c) { return switch (c) { case "ASSET" -> 0; case "EQUITY" -> 1; case "LIABILITY" -> 2; case "INCOME" -> 3; default -> 4; }; }
}
