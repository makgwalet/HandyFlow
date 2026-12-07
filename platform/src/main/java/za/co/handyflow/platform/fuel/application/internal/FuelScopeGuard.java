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

    static FuelDelivery delivery(FuelScopeService scope, FuelDelivery d) {
        if (scope != null && d != null) scope.requireDelivery(d.getTenantId(), d.getTankId());
        return d;
    }
}
