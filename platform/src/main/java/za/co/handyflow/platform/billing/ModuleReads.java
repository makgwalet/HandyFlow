package za.co.handyflow.platform.billing;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.billing.config.RefusedToday;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Whether a company may look at a module's records now, outside the module's own addresses and also without a request. It answers as the module's own pages do:
 * a module that is only reported is open, and one that is refused is not.
 */
@Component
@RequiredArgsConstructor
public class ModuleReads {

    private final EntitlementSource entitlements;
    private final EntitlementSwitches switches;
    private final RefusedToday refused;

    public boolean open(TenantId tenant, String module) {
        var now = entitlements.of(tenant);
        if (refused.test(module)) return AccessRules.decide(now, module, Action.READ, switches) == Verdict.ALLOW;
        return !switches.stages() || AccessRules.account(now, Action.READ, switches) == Verdict.ALLOW;
    }
}
