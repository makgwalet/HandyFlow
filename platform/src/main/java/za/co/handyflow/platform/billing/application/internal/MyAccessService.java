package za.co.handyflow.platform.billing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.billing.AccessRules;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.billing.EntitlementSwitches;
import za.co.handyflow.platform.billing.config.ModuleEntitlementPaths;
import za.co.handyflow.platform.billing.config.RefusedToday;
import za.co.handyflow.platform.billing.dto.MyAccessResponse;
import za.co.handyflow.platform.billing.dto.MyAccessResponse.ModuleAccess;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MyAccessService {

    private final EntitlementSource entitlements;
    private final EntitlementSwitches switches;
    private final RefusedToday refusedToday;

    public MyAccessResponse of(TenantId tenant, List<String> permissions) {
        EntitlementSnapshot s = entitlements.of(tenant);
        List<ModuleAccess> modules = ModuleEntitlementPaths.modules().stream().map(key -> module(s, key)).toList();
        return new MyAccessResponse(s.state(), s.stateUntil(), AccessRules.accountAccess(s, switches), switches.stages(), modules, permissions, s.version());
    }

    /** The same questions the server asks a request to this module: for a reported module only the account's own state counts. */
    private ModuleAccess module(EntitlementSnapshot s, String key) {
        boolean refused = refusedToday.test(key);
        Verdict read = refused ? AccessRules.decide(s, key, Action.READ, switches) : account(s, Action.READ);
        Verdict write = refused ? AccessRules.decide(s, key, Action.WRITE, switches) : account(s, Action.WRITE);
        EntitlementSnapshot.Module m = s.modules().get(key);
        return new ModuleAccess(key, read == Verdict.ALLOW, read == Verdict.ALLOW && write == Verdict.READ_ONLY,
                m == null ? null : m.source(), m == null ? null : m.tier(), m == null ? null : m.until());
    }

    private Verdict account(EntitlementSnapshot s, Action action) {
        return switches.stages() ? AccessRules.account(s, action, switches) : Verdict.ALLOW;
    }
}
