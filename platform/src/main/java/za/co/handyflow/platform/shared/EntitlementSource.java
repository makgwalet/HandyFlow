package za.co.handyflow.platform.shared;

/** The one place to ask what a company may use. Billing answers; it lives here so modules that must not depend on billing (usage) can ask too. */
public interface EntitlementSource {

    /**
     * Never null and never a guess: a cached or partly failed answer is replaced by a fresh read, and if the database cannot be read at all
     * this throws, so the request fails instead of being allowed.
     */
    EntitlementSnapshot of(TenantId tenantId);
}
