package za.co.handyflow.platform.billing;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementSource;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

/** Refuses a request when the company's {@link za.co.handyflow.platform.shared.EntitlementSnapshot} does not allow it. The rules are in {@link AccessRules}. */
@Component
@RequiredArgsConstructor
public class FeatureGuard {

    public static final String READ_ONLY_CODE = "SUBSCRIPTION_READ_ONLY";
    public static final String RESTRICTED_CODE = "SUBSCRIPTION_RESTRICTED";

    private final EntitlementSource entitlements;
    private final EntitlementSwitches switches;

    /**
     * Call at the start of any module-gated endpoint. What the request wants to do comes from its method and path.
     * 402 when the account is locked, 402 SUBSCRIPTION_READ_ONLY for a change in read-only mode, 403 when the company does not have the module.
     */
    public void requireModule(String moduleKey) {
        refuse(verdict(TenantContext.getTenantIdAsObject(), moduleKey, currentAction()), moduleKey);
    }

    /** The account's own state only, for a module that is still in report mode. Does nothing until the 7 + 30 day stages are switched on. */
    public void requireAccount(String moduleKey) {
        if (switches.stages()) refuse(AccessRules.account(entitlements.of(TenantContext.getTenantIdAsObject()), currentAction(), switches), moduleKey);
    }

    /** What the answer would be if this module, and the free-core rule, were switched on; for the report. */
    public Verdict reportVerdict(String moduleKey) {
        EntitlementSnapshot s = entitlements.of(TenantContext.getTenantIdAsObject());
        // Projects, Auditor and AP are always on, but the owner decided they will be sold, so the report says who uses them without holding them.
        if (ModuleRules.kind(moduleKey) == ModuleRules.Kind.ALWAYS_ON && !s.modules().containsKey(ModuleRules.normalise(moduleKey))) return Verdict.NOT_ON_PLAN;
        return AccessRules.decide(s, moduleKey, currentAction(), new EntitlementSwitches(switches.stages(), true));
    }

    public Verdict verdict(TenantId tenantId, String moduleKey, Action action) {
        return AccessRules.decide(entitlements.of(tenantId), moduleKey, action, switches);
    }

    /** The current tenant has the module and may change things in it. */
    public boolean hasModule(String moduleKey) {
        if (!TenantContext.hasTenant()) return false;
        return hasModuleFor(TenantContext.getTenantIdAsObject(), moduleKey);
    }

    /**
     * Same test as {@link #hasModule} for a tenant named by the caller, for requests that have no tenant context
     * (customer portal tokens carry the tenant on the access grant instead).
     */
    public boolean hasModuleFor(TenantId tenantId, String moduleKey) {
        return tenantId != null && verdict(tenantId, moduleKey, Action.WRITE) == Verdict.ALLOW;
    }

    /** Outside a web request there is nothing to look at, so it counts as a change. */
    private static Action currentAction() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) {
            HttpServletRequest r = a.getRequest();
            return ReadOnlyAllowList.actionOf(r.getMethod(), r.getRequestURI());
        }
        return Action.WRITE;
    }

    private static void refuse(Verdict verdict, String moduleKey) {
        switch (verdict) {
            case ALLOW -> { }
            case NOT_ON_PLAN -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    ("The '%s' module is not included in your current plan. " +
                    "Please upgrade to access this feature.").formatted(moduleKey));
            case ACCOUNT_LOCKED -> throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    "Your account is suspended or your subscription has ended. " +
                    "Please pay your outstanding invoice or contact support to restore access.");
            case READ_ONLY -> throw new HandyFlowException(
                    "This is read-only until your subscription is paid. You can still view and export your data, record payments, issue credit notes and add safety records.",
                    HttpStatus.PAYMENT_REQUIRED, READ_ONLY_CODE);
            case RESTRICTED -> throw new HandyFlowException(
                    "Your subscription has ended. You can still export your data. Pay your outstanding invoice or choose a plan to restore access.",
                    HttpStatus.PAYMENT_REQUIRED, RESTRICTED_CODE);
        }
    }
}
