package za.co.handyflow.platform.debtcollection.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Finds open cases that may be the same debtor opened more than once. It only reports: it never merges or changes
 * a case. Cases are linked when they share an email, a phone number (compared the way opt-outs are), a customer, or the
 * same name. A shared name alone is a weak match and is marked as such. Pure.
 */
public final class DuplicateRules {

    private DuplicateRules() {}

    public enum Reason { CUSTOMER, EMAIL, PHONE, NAME }

    public record Case(UUID id, String caseNumber, UUID customerId, String debtorName, String email, String phone, String status, BigDecimal outstanding) {}

    public record Group(List<Case> cases, Set<Reason> reasons, boolean strong, BigDecimal combinedOutstanding) {}

    /** Letters and digits only, lower case, words in alphabetical order, so "Smith, John" equals "john smith". Empty when nothing is left. */
    public static String nameKey(String name) {
        if (name == null) return "";
        String cleaned = name.toLowerCase().replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        if (cleaned.isEmpty()) return "";
        String[] words = cleaned.split(" ");
        Arrays.sort(words);
        return String.join(" ", words);
    }

    private static String contactKey(String c) {
        if (c == null || c.isBlank()) return null;
        try { return ContactNormalizer.normalize(c); } catch (IllegalArgumentException e) { return null; }
    }

    public static List<Group> find(List<Case> cases) {
        int n = cases.size();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        Map<Reason, Map<String, List<Integer>>> index = new HashMap<>();
        for (Reason r : Reason.values()) index.put(r, new HashMap<>());
        for (int i = 0; i < n; i++) {
            Case c = cases.get(i);
            if (c.customerId() != null) index.get(Reason.CUSTOMER).computeIfAbsent(c.customerId().toString(), k -> new ArrayList<>()).add(i);
            String e = contactKey(c.email()); if (e != null) index.get(Reason.EMAIL).computeIfAbsent(e, k -> new ArrayList<>()).add(i);
            String p = contactKey(c.phone()); if (p != null && !p.contains("@")) index.get(Reason.PHONE).computeIfAbsent(p, k -> new ArrayList<>()).add(i);
            String nk = nameKey(c.debtorName()); if (!nk.isEmpty()) index.get(Reason.NAME).computeIfAbsent(nk, k -> new ArrayList<>()).add(i);
        }
        Map<Integer, Set<Reason>> reasonsByRoot = new HashMap<>();
        for (Map.Entry<Reason, Map<String, List<Integer>>> e : index.entrySet()) {
            for (List<Integer> idx : e.getValue().values()) {
                if (idx.size() < 2) continue;
                for (int k = 1; k < idx.size(); k++) union(parent, idx.get(0), idx.get(k));
            }
        }
        for (Map.Entry<Reason, Map<String, List<Integer>>> e : index.entrySet()) {
            for (List<Integer> idx : e.getValue().values()) {
                if (idx.size() < 2) continue;
                reasonsByRoot.computeIfAbsent(find(parent, idx.get(0)), k -> EnumSet.noneOf(Reason.class)).add(e.getKey());
            }
        }
        Map<Integer, List<Case>> byRoot = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) byRoot.computeIfAbsent(find(parent, i), k -> new ArrayList<>()).add(cases.get(i));
        List<Group> out = new ArrayList<>();
        for (Map.Entry<Integer, List<Case>> e : byRoot.entrySet()) {
            if (e.getValue().size() < 2) continue;
            Set<Reason> reasons = reasonsByRoot.getOrDefault(e.getKey(), EnumSet.noneOf(Reason.class));
            boolean strong = reasons.stream().anyMatch(r -> r != Reason.NAME);
            BigDecimal total = e.getValue().stream().map(c -> c.outstanding() == null ? BigDecimal.ZERO : c.outstanding()).reduce(BigDecimal.ZERO, BigDecimal::add);
            List<Case> sorted = new ArrayList<>(e.getValue());
            sorted.sort(Comparator.comparing(Case::caseNumber, Comparator.nullsLast(Comparator.naturalOrder())));
            out.add(new Group(sorted, reasons, strong, total));
        }
        out.sort(Comparator.comparing(Group::strong).reversed().thenComparing(Group::combinedOutstanding, Comparator.reverseOrder())
                .thenComparing(g -> g.cases().get(0).caseNumber(), Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) { parent[x] = parent[parent[x]]; x = parent[x]; }
        return x;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a), rb = find(parent, b);
        if (ra != rb) parent[Math.max(ra, rb)] = Math.min(ra, rb);
    }
}
