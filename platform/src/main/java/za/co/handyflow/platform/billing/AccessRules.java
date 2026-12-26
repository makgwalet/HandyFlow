package za.co.handyflow.platform.billing;

import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;
import za.co.handyflow.platform.shared.EntitlementState.Access;

/** Turns what a company has into yes or no for one request. Pure. AccessRulesTest holds the table of state by action. */
public final class AccessRules {

    /** What the request wants to do. ALLOWED_WRITE is a change that read-only mode still accepts ({@link ReadOnlyAllowList}). */
    public enum Action { READ, WRITE, ALLOWED_WRITE, EXPORT }

    public enum Verdict {
        ALLOW,
        /** 403: the company does not have this module. */
        NOT_ON_PLAN,
        /** 402 SUBSCRIPTION_READ_ONLY. */
        READ_ONLY,
        /** 402 SUBSCRIPTION_RESTRICTED: only exports. */
        RESTRICTED,
        /** 402: the account is suspended, cancelled, closed or has no subscription. */
        ACCOUNT_LOCKED
    }

    private AccessRules() {}

    public static Verdict decide(EntitlementSnapshot s, String moduleKey, Action action, EntitlementSwitches on) {
        String key = ModuleRules.normalise(moduleKey);
        if (key == null) return Verdict.NOT_ON_PLAN;
        ModuleRules.Kind kind = ModuleRules.kind(key);
        // Until the stages are switched on, the shared services answer whatever the account's state, as they always have.
        if (kind == ModuleRules.Kind.ALWAYS_ON && !on.stages()) return Verdict.ALLOW;
        Verdict account = account(s, action, on);
        if (account != Verdict.ALLOW || kind == ModuleRules.Kind.ALWAYS_ON) return account;
        if (kind == ModuleRules.Kind.FREE_CORE && !on.freeCore()) return Verdict.ALLOW;
        EntitlementSnapshot.Module m = s.modules().get(key);
        if (m == null) return Verdict.NOT_ON_PLAN;
        if (!on.stages()) return m.access() == Access.FULL ? Verdict.ALLOW : Verdict.NOT_ON_PLAN;
        Verdict v = allows(m.access(), action);
        return v == Verdict.RESTRICTED ? Verdict.NOT_ON_PLAN : v;
    }

    /** The account alone, whatever the module. */
    public static Verdict account(EntitlementSnapshot s, Action action, EntitlementSwitches on) {
        if (!on.stages()) return s.accountOpen() ? Verdict.ALLOW : Verdict.ACCOUNT_LOCKED;
        return allows(s.state().access(), action);
    }

    /** The access the account has now, given what is switched on; for screens. */
    public static Access accountAccess(EntitlementSnapshot s, EntitlementSwitches on) {
        if (!on.stages()) return s.accountOpen() ? Access.FULL : Access.NONE;
        EntitlementState state = s.state();
        return state.access();
    }

    private static Verdict allows(Access access, Action action) {
        return switch (access) {
            case FULL -> Verdict.ALLOW;
            case READ_ONLY -> action == Action.WRITE ? Verdict.READ_ONLY : Verdict.ALLOW;
            case EXPORT_ONLY -> action == Action.EXPORT ? Verdict.ALLOW : Verdict.RESTRICTED;
            case NONE -> Verdict.ACCOUNT_LOCKED;
        };
    }
}
