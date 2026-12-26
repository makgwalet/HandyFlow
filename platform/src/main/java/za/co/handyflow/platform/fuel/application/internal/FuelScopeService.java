package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.fuel.domain.model.FuelDivision;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;
import za.co.handyflow.platform.fuel.domain.model.FuelUserScope;
import za.co.handyflow.platform.fuel.domain.repository.FuelDepotRepository;
import za.co.handyflow.platform.fuel.domain.repository.FuelTankRepository;
import za.co.handyflow.platform.fuel.domain.repository.FuelUserScopeRepository;
import za.co.handyflow.platform.fuel.dto.ScopeDtos.MyScope;
import za.co.handyflow.platform.fuel.dto.ScopeDtos.SaveScopeRequest;
import za.co.handyflow.platform.fuel.dto.ScopeDtos.UserScope;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * Phase 8c (G01): limits a user to some divisions and some depots. This is one more control beside the tenant's division
 * rules, never a replacement: a user's permission still has to allow the call, and the company's divisions still have to be active.
 * <ul>
 *   <li>A user with no scope rows is unrestricted. Existing users therefore keep exactly the access they have.</li>
 *   <li>Division rows: a division-gated route is allowed only if the user has at least one of the route's divisions.</li>
 *   <li>Depot rows: a route about one tank or one depot is allowed only if that tank sits in one of the user's depots. A tank with no depot is
 *       refused to a depot-limited user. Tank and depot lists are filtered the same way.</li>
 *   <li>Shared lists and reports that are not tied to one tank or depot are not depot-filtered here (see the gap register).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class FuelScopeService {

    private final FuelUserScopeRepository scopes;
    private final FuelTankRepository tanks;
    private final FuelDepotRepository depots;

    // Optional, so the three-argument constructor in existing tests keeps working. Used to place a delivery, dispatch or receipt in a depot.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.fuel.domain.repository.FuelDeliveryRepository deliveryRepo;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.fuel.domain.repository.FuelDispatchRepository dispatchRepo;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.fuel.domain.repository.FuelReceiptRepository receiptRepo;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.ScopeFilter roleScopes;

    /**
     * A user's scope is read on every Fuel request, so it is kept for a few seconds. Saving a user's limits evicts that user at once on this node;
     * on another node a change can take up to {@link #CACHE_NANOS} to be seen. Kept short because a limit that is added should bite quickly.
     */
    static final long CACHE_NANOS = 15_000_000_000L;
    private record Cached(Scope scope, long at) {}
    private final java.util.concurrent.ConcurrentHashMap<String, Cached> cache = new java.util.concurrent.ConcurrentHashMap<>();
    java.util.function.LongSupplier nanos = System::nanoTime;

    /** The signed-in user, or null for impersonation sessions and calls with no identified user (which are not limited here). */
    public static UUID currentUserOrNull() {
        String id = za.co.handyflow.platform.shared.TenantContext.getUserId();
        if (id == null || za.co.handyflow.platform.shared.TenantContext.isImpersonation()) return null;
        try { return UUID.fromString(id); } catch (IllegalArgumentException e) { return null; }
    }

    /**
     * What a user may reach. Empty sets mean no limit of that kind.
     *
     * @param byRole the depots are (also) limited by the places the user's roles are for; what is outside is then "not found", as everywhere else
     */
    public record Scope(Set<FuelDivision> divisions, Set<UUID> depotIds, boolean byRole) {
        public Scope(Set<FuelDivision> divisions, Set<UUID> depotIds) { this(divisions, depotIds, false); }

        public static final Scope UNRESTRICTED = new Scope(Set.of(), Set.of());

        public boolean restricted() { return !divisions.isEmpty() || !depotIds.isEmpty(); }

        public boolean allowsAnyOf(Set<FuelDivision> required) {
            if (divisions.isEmpty() || required == null || required.isEmpty()) return true;
            for (FuelDivision d : required) if (divisions.contains(d)) return true;
            return false;
        }

        public boolean allowsDepot(UUID depotId) {
            if (depotIds.isEmpty()) return true;
            return depotId != null && depotIds.contains(depotId);
        }
    }

    /** What an API path is about, when it names one tank or one depot. */
    public record Target(Kind kind, UUID id) { public enum Kind { TANK, DEPOT, DELIVERY, DISPATCH, RECEIPT } }

    /** Finds a tank or depot id in a Fuel path such as /api/v1/fuel/tanks/{id}/receive or /api/v1/fuel/forecourt/tanks/{id}/reconciliation. */
    public static Optional<Target> targetOf(String path) {
        if (path == null || !path.startsWith(FuelDivisionRules.PREFIX)) return Optional.empty();
        String[] seg = path.substring(FuelDivisionRules.PREFIX.length()).split("/");
        // seg[0] is empty because the remainder starts with "/"
        List<String> parts = new ArrayList<>();
        for (String s : seg) if (!s.isEmpty()) parts.add(s);
        int at = !parts.isEmpty() && "forecourt".equals(parts.get(0)) ? 1 : 0;
        if (parts.size() <= at + 1) return Optional.empty();
        String kind = parts.get(at);
        Target.Kind k = switch (kind) {
            case "tanks" -> Target.Kind.TANK;
            case "depots" -> Target.Kind.DEPOT;
            case "deliveries" -> Target.Kind.DELIVERY; // audit E4: a delivery, dispatch or receipt is in the depot of its tank
            case "dispatches" -> Target.Kind.DISPATCH;
            case "receipts" -> Target.Kind.RECEIPT;
            default -> null;
        };
        if (k == null) return Optional.empty();
        try { return Optional.of(new Target(k, UUID.fromString(parts.get(at + 1)))); }
        catch (IllegalArgumentException e) { return Optional.empty(); } // e.g. /tanks/utilization-forecast
    }

    @Transactional(readOnly = true)
    public Scope scopeOf(TenantId tenantId, UUID userId) {
        if (userId == null) return Scope.UNRESTRICTED;
        String key = tenantId.getValue() + "/" + userId;
        long now = nanos.getAsLong();
        Cached hit = cache.get(key);
        if (hit != null && now - hit.at() < CACHE_NANOS) return hit.scope();
        Scope fresh = load(tenantId, userId);
        cache.put(key, new Cached(fresh, now));
        return fresh;
    }

    private Scope load(TenantId tenantId, UUID userId) {
        Set<FuelDivision> divisions = EnumSet.noneOf(FuelDivision.class);
        Set<UUID> depotIds = new HashSet<>();
        for (FuelUserScope s : scopes.findByUser(tenantId, userId)) {
            if (s.getDivision() != null) divisions.add(s.getDivision());
            if (s.getDepotId() != null) depotIds.add(s.getDepotId());
        }
        Set<UUID> places = roleScopes == null ? null : roleScopes.records(tenantId, userId, "fuel", za.co.handyflow.platform.shared.ScopeFilter.Source.FUEL_DEPOT);
        if (divisions.isEmpty() && depotIds.isEmpty() && places == null) return Scope.UNRESTRICTED;
        return new Scope(divisions, za.co.handyflow.platform.shared.ScopeFilter.both(depotIds, places), places != null);
    }

    /** Throws 403 when the user's limits exclude every division the route belongs to. */
    @Transactional(readOnly = true)
    public void requireDivision(TenantId tenantId, UUID userId, Set<FuelDivision> anyOf) {
        if (anyOf == null || anyOf.isEmpty()) return;
        Scope s = scopeOf(tenantId, userId);
        if (s.allowsAnyOf(anyOf)) return;
        String names = anyOf.stream().sorted().map(FuelDivisionRules::label).collect(java.util.stream.Collectors.joining(" or "));
        throw new HandyFlowException("Your access is limited to other divisions, so you cannot use " + names + ". An administrator can change this under Fuel > Setup > Access limits.",
                HttpStatus.FORBIDDEN, "FUEL_SCOPE_DIVISION");
    }

    /** Throws 403 when the path names a tank or depot outside the user's depots. A tank or depot that does not exist is left for the controller to report. */
    @Transactional(readOnly = true)
    public void requireTarget(TenantId tenantId, UUID userId, Target target) {
        if (target == null) return;
        Scope s = scopeOf(tenantId, userId);
        if (s.depotIds().isEmpty()) return;
        UUID depotId;
        if (target.kind() == Target.Kind.DEPOT) depotId = target.id();
        else {
            UUID tankId = target.kind() == Target.Kind.TANK ? target.id() : tankOfRecord(tenantId, target);
            if (tankId == null) return; // record not found (the controller reports that) or not tied to a tank
            Optional<FuelTank> t = tanks.findActiveById(tenantId, tankId);
            if (t.isEmpty()) return;
            depotId = t.get().getDepotId();
        }
        if (!s.allowsDepot(depotId)) {
            throw otherDepot(s);
        }
    }

    /**
     * Service-layer check (audit E4): the tank a request actually touches must sit in one of the user's depots. The URL check only sees
     * paths shaped /tanks/{id}, so transfers, adjustment approvals, deliveries and shifts got past it. A user with no depot limit, and
     * calls with no identified user (schedulers, impersonation), are not limited here.
     */
    @Transactional(readOnly = true)
    public void requireDepotAccess(TenantId tenantId, UUID userId, UUID depotId) {
        Scope s = scopeOf(tenantId, userId);
        if (s.depotIds().isEmpty() || s.allowsDepot(depotId)) return;
        throw otherDepot(s);
    }

    private static HandyFlowException otherDepot(Scope s) {
        if (s.byRole()) return new HandyFlowException("Not found", HttpStatus.NOT_FOUND, "NOT_FOUND");
        return new HandyFlowException("Your access is limited to other depots, so you cannot use this one. An administrator can change this under Fuel > Setup > Access limits.",
                HttpStatus.FORBIDDEN, "FUEL_SCOPE_DEPOT");
    }

    /** {@link #requireDepotAccess} for the signed-in user and the tank being changed. */
    public void requireTank(FuelTank tank) {
        if (tank == null) return;
        UUID user = currentUserOrNull();
        if (user == null) return;
        requireDepotAccess(tank.getTenantId(), user, tank.getDepotId());
    }

    /** A delivery follows its tank. A delivery with no tank yet cannot be placed in a depot, so it is not limited here. */
    public void requireDelivery(TenantId tenantId, UUID tankId) {
        if (tankId == null) return;
        UUID user = currentUserOrNull();
        if (user == null) return;
        Scope s = scopeOf(tenantId, user);
        if (s.depotIds().isEmpty()) return;
        UUID depotId = tanks.findActiveById(tenantId, tankId).map(FuelTank::getDepotId).orElse(null);
        if (!s.allowsDepot(depotId)) requireDepotAccess(tenantId, user, depotId);
    }

    /** The tank a delivery, dispatch or receipt belongs to, or null when it is not found or has none. */
    private UUID tankOfRecord(TenantId tenantId, Target target) {
        return switch (target.kind()) {
            case DELIVERY -> deliveryRepo == null ? null : deliveryRepo.findActiveById(tenantId, target.id()).map(d -> d.getTankId()).orElse(null);
            case DISPATCH -> dispatchRepo == null ? null : dispatchRepo.findActiveById(tenantId, target.id()).map(d -> d.getTankId()).orElse(null);
            case RECEIPT -> receiptRepo == null ? null : receiptRepo.findActiveById(tenantId, target.id()).map(r -> r.getTankId()).orElse(null);
            default -> null;
        };
    }

    /** The tank ids the user may see, or null when the user has no depot limit. */
    @Transactional(readOnly = true)
    public Set<UUID> allowedTankIds(TenantId tenantId, UUID userId) {
        Scope s = scopeOf(tenantId, userId);
        if (s.depotIds().isEmpty()) return null;
        Set<UUID> out = new HashSet<>();
        for (FuelTank t : tanks.findAllActive(tenantId)) if (t.getDepotId() != null && s.depotIds().contains(t.getDepotId())) out.add(t.getId());
        return out;
    }

    /**
     * Whether a depot-limited user may see a shift. A shift's takings are for the whole shift, so it is shown only when every pump read in it
     * is on a tank in the user's depots, and it has at least one reading. Pure, so it can be tested without a database.
     */
    public static boolean shiftVisible(Set<UUID> allowedTankIds, Collection<UUID> readingTankIds) {
        if (allowedTankIds == null) return true;
        return !readingTankIds.isEmpty() && allowedTankIds.containsAll(readingTankIds);
    }

    /**
     * Whether a depot-limited user may see a record made of loads or tied to a tank, such as a route (its stops) or an order. It is visible when none of its
     * loads has a tank yet (nothing places it in a depot), or when at least one of them is on a tank in the user's depots. Seeing it does not allow changing
     * a load in another depot: each load is still checked on its own. Pure, so it can be tested without a database.
     */
    public static boolean linkedVisible(Set<UUID> allowedTankIds, Collection<UUID> tankIds) {
        if (allowedTankIds == null) return true;
        boolean any = false;
        for (UUID id : tankIds) {
            if (id == null) continue;
            any = true;
            if (allowedTankIds.contains(id)) return true;
        }
        return !any;
    }

    /** The tanks the signed-in user may see, or null when there is no limit or no identified user (schedulers, impersonation). */
    @Transactional(readOnly = true)
    public Set<UUID> allowedTankIdsForCurrentUser(TenantId tenantId) {
        UUID user = currentUserOrNull();
        return user == null ? null : allowedTankIds(tenantId, user);
    }

    /** Throws 403 when {@link #linkedVisible} is false for the signed-in user. */
    @Transactional(readOnly = true)
    public void requireLinked(TenantId tenantId, Collection<UUID> tankIds) {
        if (linkedVisible(allowedTankIdsForCurrentUser(tenantId), tankIds)) return;
        throw otherDepot(scopeOf(tenantId, currentUserOrNull()));
    }

    /** The depot ids the user may see, or null when the user has no depot limit. */
    @Transactional(readOnly = true)
    public Set<UUID> allowedDepotIds(TenantId tenantId, UUID userId) {
        Scope s = scopeOf(tenantId, userId);
        return s.depotIds().isEmpty() ? null : s.depotIds();
    }

    // ── administration ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<UserScope> list(TenantId tenantId) {
        Map<UUID, List<String>> divisions = new LinkedHashMap<>();
        Map<UUID, List<UUID>> depotIds = new LinkedHashMap<>();
        for (FuelUserScope s : scopes.findAllForTenant(tenantId)) {
            divisions.computeIfAbsent(s.getUserId(), k -> new ArrayList<>());
            depotIds.computeIfAbsent(s.getUserId(), k -> new ArrayList<>());
            if (s.getDivision() != null) divisions.get(s.getUserId()).add(s.getDivision().name());
            if (s.getDepotId() != null) depotIds.get(s.getUserId()).add(s.getDepotId());
        }
        List<UserScope> out = new ArrayList<>();
        divisions.forEach((u, d) -> out.add(new UserScope(u, d, depotIds.get(u))));
        return out;
    }

    /** Replaces the user's whole set of limits. Empty lists remove every limit, which makes the user unrestricted again. */
    @Transactional
    public UserScope replace(TenantId tenantId, UUID userId, SaveScopeRequest req, UUID by) {
        List<String> wanted = req == null || req.divisions() == null ? List.of() : req.divisions();
        List<UUID> wantedDepots = req == null || req.depotIds() == null ? List.of() : req.depotIds();
        Set<FuelDivision> divisions = EnumSet.noneOf(FuelDivision.class);
        for (String d : wanted) {
            try { divisions.add(FuelDivision.valueOf(d)); }
            catch (IllegalArgumentException | NullPointerException e) { throw new IllegalArgumentException("Unknown division: " + d); }
        }
        Set<UUID> depotSet = new LinkedHashSet<>(wantedDepots);
        for (UUID depotId : depotSet) {
            if (depotId == null || depots.findActiveById(tenantId, depotId).isEmpty()) throw new IllegalArgumentException("A depot in the list was not found.");
        }
        cache.remove(tenantId.getValue() + "/" + userId);
        scopes.deleteByUser(tenantId, userId);
        scopes.flush();
        List<FuelUserScope> rows = new ArrayList<>();
        for (FuelDivision d : divisions) rows.add(FuelUserScope.division(tenantId, userId, d, by));
        for (UUID depotId : depotSet) rows.add(FuelUserScope.depot(tenantId, userId, depotId, by));
        if (!rows.isEmpty()) scopes.saveAll(rows);
        cache.remove(tenantId.getValue() + "/" + userId);
        return new UserScope(userId, divisions.stream().map(Enum::name).sorted().toList(), List.copyOf(depotSet));
    }

    @Transactional(readOnly = true)
    public MyScope mine(TenantId tenantId, UUID userId) {
        Scope s = scopeOf(tenantId, userId);
        return new MyScope(s.restricted(), s.divisions().stream().map(Enum::name).sorted().toList(), List.copyOf(s.depotIds()));
    }
}
