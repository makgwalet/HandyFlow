package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.fuel.domain.model.FuelDelivery;
import za.co.handyflow.platform.fuel.domain.model.FuelTank;

/**
 * Null-safe calls into {@link FuelScopeService} for services that take it as an optional field (so existing constructors and
 * {@code @InjectMocks} tests keep working). With no scope service wired, nothing is limited.
 */
final class FuelScopeGuard {
    private FuelScopeGuard() {}

    static FuelTank tank(FuelScopeService scope, FuelTank tank) {
        if (scope != null) scope.requireTank(tank);
        return tank;
    }

    /** The tanks the signed-in user may see, or null for no limit. */
    static java.util.Set<java.util.UUID> allowedTanks(FuelScopeService scope, za.co.handyflow.platform.shared.TenantId tenantId) {
        return scope == null ? null : scope.allowedTankIdsForCurrentUser(tenantId);
    }

    /** A route or order built from loads: refused when none of its loads is in the user's depots (a record with no tanked load is not limited). */
    static void linked(FuelScopeService scope, za.co.handyflow.platform.shared.TenantId tenantId, java.util.Collection<java.util.UUID> tankIds) {
        if (scope != null) scope.requireLinked(tenantId, tankIds);
    }

    static FuelDelivery delivery(FuelScopeService scope, FuelDelivery d) {
        if (scope != null && d != null) scope.requireDelivery(d.getTenantId(), d.getTankId());
        return d;
    }
}
