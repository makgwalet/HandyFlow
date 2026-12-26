package za.co.handyflow.platform.shared;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * What one company may use, worked out once from tenant_modules and the price book by billing's EntitlementCalculator.
 * It says what the company has. Whether a request is refused is decided in billing (AccessRules), which also knows what is switched on.
 *
 * @param accountOpen the rule used until the 7 + 30 day stages are switched on: on trial, active or past due
 * @param stateUntil  when the state ends by itself (trial end, end of the 7 or 30 days, end of paid time); null when nothing is booked
 * @param modules     by module key. A module that is missing is one the company has never had
 * @param limits      monthly limits of the company's platform tier by metric, for example INVOICES_ISSUED; empty without a tier
 * @param version     tenants.token_version, the number that also makes old tokens stale
 */
public record EntitlementSnapshot(UUID tenantId, EntitlementState state, boolean accountOpen, Instant stateUntil,
                                  Map<String, Module> modules, String usageTier, Map<String, Limit> limits, long version) {

    /** Why the company has the module. LEGACY: it came with the old plan; not invoiced (V1523). FREE_CORE: earned by a priced module. */
    public enum Source { SUBSCRIBED, TRIAL, LEGACY, FREE_CORE }

    /** @param access never NONE; EXPORT_ONLY for a module that ended more than 30 days ago @param tier null when no tier is set @param until end of the current access, or null */
    public record Module(String key, Source source, EntitlementState.Access access, String tier, boolean priced, Instant until) {}

    public record Limit(int value, boolean provisional) {}

    public EntitlementSnapshot {
        modules = Map.copyOf(modules);
        limits = Map.copyOf(limits);
    }
}
