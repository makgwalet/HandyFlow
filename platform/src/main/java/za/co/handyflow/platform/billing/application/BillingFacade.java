package za.co.handyflow.platform.billing.application;

import za.co.handyflow.platform.shared.TenantId;

/**
 * Public contract for the Billing module.
 * Other modules use this interface — never the internals.
 * Every answer comes from the company's EntitlementSnapshot.
 */
public interface BillingFacade {

    /** True while the company has full access to what it holds. */
    boolean hasActiveSubscription(TenantId tenantId);

    /** True when the company has the module and may change things in it. */
    boolean isModuleActive(TenantId tenantId, String moduleKey);

    /** True when the company may do anything at all with the module, even only read or export. Used for the permissions in a token. */
    boolean holdsModule(TenantId tenantId, String moduleKey);
}
