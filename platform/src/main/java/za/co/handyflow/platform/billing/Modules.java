package za.co.handyflow.platform.billing;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.application.BillingFacade;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

/**
 * The one check every module seam uses to ask "does this tenant have module X?" (module seam step 1).
 * Use it before writing into, reading from or linking to another module. The rules are in {@link ModuleRules}.
 *
 * This answers what the tenant has, whatever handyflow.entitlement.enforce says: enforcement decides whether a
 * request is refused, this decides whether a seam hands over. To change behaviour safely, go through {@link Seams}.
 */
@Component
@RequiredArgsConstructor
public class Modules {

    private final FeatureGuard  featureGuard;
    private final BillingFacade billingFacade;

    /** For the current request's tenant; false when there is no tenant. */
    public boolean isOn(String moduleKey) {
        if (!TenantContext.hasTenant()) return false;
        return isOn(TenantContext.getTenantIdAsObject(), moduleKey);
    }

    /** For a named tenant: listeners, schedulers and portals that run without a tenant context. */
    public boolean isOn(TenantId tenantId, String moduleKey) {
        String key = ModuleRules.normalise(moduleKey);
        if (tenantId == null || key == null) return false;
        return switch (ModuleRules.kind(key)) {
            case ALWAYS_ON -> true;
            case FREE_CORE -> ModuleRules.isOn(key, billingFacade.hasActiveSubscription(tenantId), false);
            // hasModuleFor already checks suspended/cancelled, an accessible subscription and the module itself.
            case PAID      -> featureGuard.hasModuleFor(tenantId, key);
        };
    }
}
