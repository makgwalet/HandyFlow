package za.co.handyflow.platform.insurance.domain.model;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/** Pure access rules: which types of cover a limited user may see, and when a claim settlement needs a second person. */
public final class InsAccessRules {
    private InsAccessRules() {}

    /** {@code scope} null or empty means no limit. */
    public static boolean allows(Collection<String> scope, String line) {
        return scope == null || scope.isEmpty() || scope.contains(line);
    }

    public static boolean limited(Collection<String> scope) { return scope != null && !scope.isEmpty(); }

    /** The SQL piece that keeps only the user's types of cover, e.g. " AND p.line_of_business IN (?,?) ". A single space when there is no limit. */
    public static String limitSql(Collection<String> scope, String column) {
        if (!limited(scope)) return " ";
        return " AND " + column + " IN (" + String.join(",", java.util.Collections.nCopies(scope.size(), "?")) + ") ";
    }

    /** Lines that can be limited to. */
    public static final List<String> LINES = InsuranceRules.LINES;

    /** First problem with a list of lines to limit someone to, or null. An empty list means "no limit". */
    public static String scopeProblem(Collection<String> lines) {
        if (lines == null) return null;
        for (String l : lines) if (!LINES.contains(l)) return "Unknown type of cover: " + l;
        return null;
    }

    /**
     * Whether settling a claim needs the second-person check. Off by default. When on, an amount at or below the threshold
     * (if one is set) is left alone, so small claims are not held up.
     */
    public static boolean settlementNeedsApproval(boolean switchedOn, BigDecimal threshold, BigDecimal settlement) {
        if (!switchedOn) return false;
        if (threshold == null) return true;
        return settlement != null && settlement.compareTo(threshold) > 0;
    }

    public static Set<String> distinct(Collection<String> lines) { return lines == null ? Set.of() : Set.copyOf(lines); }

    // ── entities ────────────────────────────────────────────────────────────

    /** {@code scope} null or empty means no limit. A policy with no entity is not visible to someone limited to entities. */
    public static boolean allowsEntity(Collection<java.util.UUID> scope, java.util.UUID entityId) {
        return scope == null || scope.isEmpty() || (entityId != null && scope.contains(entityId));
    }

    /**
     * SQL piece keeping only the user's entities. {@code alias} is the policy table alias ("p"), or another table's alias that has a
     * {@code policy_id} column ("a" for approvals); {@code direct} says whether the alias is the policy table itself.
     */
    public static String entitySql(Collection<java.util.UUID> scope, String alias, boolean direct) {
        if (scope == null || scope.isEmpty()) return " ";
        String in = String.join(",", java.util.Collections.nCopies(scope.size(), "?"));
        if (direct) return " AND " + alias + ".legal_entity_id IN (" + in + ") ";
        return " AND " + alias + ".policy_id IN (SELECT x.id FROM ins_policies x WHERE x.tenant_id = " + alias + ".tenant_id AND x.legal_entity_id IN (" + in + ")) ";
    }

    /** The table alias in a column like "p.line_of_business" ("p"), or "" when there is none. */
    public static String aliasOf(String column) {
        int dot = column == null ? -1 : column.indexOf('.');
        return dot < 0 ? "" : column.substring(0, dot);
    }
}
