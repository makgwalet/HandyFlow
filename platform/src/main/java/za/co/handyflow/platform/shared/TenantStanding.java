package za.co.handyflow.platform.shared;

import java.util.UUID;

/**
 * How far a company may be used by a machine caller, given its subscription. A small port so a module that must not depend on billing (API keys)
 * can ask; the Security module supplies the answer from the subscription.
 */
public interface TenantStanding {
    enum Level { FULL, READ_ONLY, BLOCKED }

    Level levelOf(UUID tenantId);
}
