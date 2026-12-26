package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.AccessRules;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.billing.EntitlementSwitches;
import za.co.handyflow.platform.billing.application.BillingFacade;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantId;

@Service
@RequiredArgsConstructor
class BillingFacadeImpl implements BillingFacade {

    private final EntitlementSource entitlements;
    private final EntitlementSwitches switches;

    @Override
    public boolean hasActiveSubscription(TenantId tenantId) {
        return AccessRules.account(entitlements.of(tenantId), Action.WRITE, switches) == Verdict.ALLOW;
    }

    @Override
    public boolean isModuleActive(TenantId tenantId, String moduleKey) {
        return AccessRules.decide(entitlements.of(tenantId), moduleKey, Action.WRITE, switches) == Verdict.ALLOW;
    }

    @Override
    public boolean holdsModule(TenantId tenantId, String moduleKey) {
        return AccessRules.decide(entitlements.of(tenantId), moduleKey, Action.EXPORT, switches) == Verdict.ALLOW;
    }
}
