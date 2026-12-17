package za.co.handyflow.platform.agriculture.domain.rules;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Which farms a user may use. Pure rules, no database. A user with no stored restriction may use every farm of the tenant (the state
 * every user is in before anyone sets anything). A restricted user may use exactly the farms listed, which can be none.
 * See docs/agriculture/AGRICULTURE-FARM-ACCESS-AUDIT-2026-12-17.md.
 */
public final class AgFarmAccessRules {

    private AgFarmAccessRules() {}

    public record Scope(boolean restricted, Set<UUID> farmIds) {
        public Scope {
            farmIds = Set.copyOf(farmIds == null ? Set.of() : farmIds);
        }
    }

    public static final Scope UNRESTRICTED = new Scope(false, Set.of());

    public static Scope restrictedTo(Collection<UUID> farmIds) {
        return new Scope(true, normalise(farmIds));
    }

    /** The stored flag (null when the user has no row) and the stored farm list. An unrestricted user's list is ignored. */
    public static Scope fromStored(Boolean restrictedFlag, Collection<UUID> storedFarmIds) {
        if (restrictedFlag == null || !restrictedFlag) return UNRESTRICTED;
        return restrictedTo(storedFarmIds);
    }

    /** May this user use this farm? A null farm is allowed only for an unrestricted user. */
    public static boolean canUse(Scope scope, UUID farmId) {
        if (!scope.restricted()) return true;
        return farmId != null && scope.farmIds().contains(farmId);
    }

    /** Only unrestricted users may create a farm (owner decision, 2026-12-17). */
    public static boolean mayCreateFarm(Scope scope) {
        return !scope.restricted();
    }

    /** Keeps the items whose farm the user may use, in their original order. */
    public static <T> List<T> filter(Scope scope, Collection<T> items, Function<T, UUID> farmOf) {
        if (!scope.restricted()) return new ArrayList<>(items);
        List<T> out = new ArrayList<>();
        for (T item : items) if (canUse(scope, farmOf.apply(item))) out.add(item);
        return out;
    }

    /** Drops nulls and duplicates, keeping the order. */
    public static Set<UUID> normalise(Collection<UUID> ids) {
        Set<UUID> out = new LinkedHashSet<>();
        if (ids != null) for (UUID id : ids) if (id != null) out.add(id);
        return out;
    }

    /**
     * Of these people, those who may use this farm. For a reminder about a farm: someone limited to other farms is not told about this one.
     * A person whose scope the lookup cannot place (no user behind them) is kept, as before.
     */
    public static <T> java.util.List<T> thoseWhoMayUse(java.util.List<T> people, java.util.function.Function<T, Scope> scopeOf, UUID farmId) {
        java.util.List<T> out = new java.util.ArrayList<>();
        for (T person : people) if (canUse(scopeOf.apply(person), farmId)) out.add(person);
        return out;
    }
}
