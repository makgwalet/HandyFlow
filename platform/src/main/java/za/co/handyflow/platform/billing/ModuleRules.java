package za.co.handyflow.platform.billing;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Which kind each module key is, as plain rules with no Spring or database (module seam step 1).
 * {@link AccessRules} applies them to a company; the web hook useModule mirrors the lists in moduleRules.ts.
 *
 * Three kinds of module key:
 *  - ALWAYS_ON: platform services every module relies on (seam rule "shared services always on"), plus AP, Projects
 *    and Auditor, which decision M5 made platform services. Never refused. (Accountant was one of these until patch 1025:
 *    the owner made it a paid module on 26 Dec 2026.)
 *  - FREE_CORE: Customers/CRM, Catalogue and Invoicing, free with any paid module (decision M1). Until that rule is switched on
 *    (handyflow.entitlement.free-core-rule) they are on while the account is open.
 *  - PAID: everything else. On only when the account is open and the tenant holds the module (tenant_modules).
 */
public final class ModuleRules {

    public enum Kind { ALWAYS_ON, FREE_CORE, PAID }

    /** Shared platform services (audit seam rules) and the M5 platform services. */
    public static final Set<String> ALWAYS_ON = Set.of(
            "approvals", "capture", "notifications", "audit-trail", "documents", "evidence", "secure-access",
            "webhooks", "bank-accounts",
            "ap", "projects", "auditor");

    /** Free with any paid module (M1). */
    public static final Set<String> FREE_CORE = Set.of("crm", "customers", "catalogue", "invoicing");

    private ModuleRules() {}

    /** Lower case, trimmed; null for a blank key. */
    public static String normalise(String key) {
        if (key == null) return null;
        String k = key.trim().toLowerCase(Locale.ROOT);
        return k.isEmpty() ? null : k;
    }

    public static Kind kind(String key) {
        String k = normalise(key);
        if (k != null && ALWAYS_ON.contains(k)) return Kind.ALWAYS_ON;
        if (k != null && FREE_CORE.contains(k)) return Kind.FREE_CORE;
        return Kind.PAID;
    }

    /** Comma-separated module keys, normalised; empty for null or blank. */
    public static Set<String> parseKeys(String csv) {
        if (csv == null || csv.isBlank()) return Set.of();
        return Arrays.stream(csv.split(","))
                .map(ModuleRules::normalise)
                .filter(k -> k != null)
                .collect(Collectors.toUnmodifiableSet());
    }
}
