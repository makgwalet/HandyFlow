package za.co.handyflow.platform.identity;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;

public interface TenantFacade {
    Optional<TenantDetails> findTenantDetails(TenantId tenantId);

    /** The business behind a public page address (its slug), or empty when there is none. */
    default Optional<TenantId> findTenantIdBySlug(String slug) {
        return Optional.empty();
    }

    /** The tenant's curated brand colour name (NAVY, OCEAN, TEAL, VIOLET, EMERALD, CHARCOAL), used on documents. */
    default Optional<String> findBrandColor(TenantId tenantId) {
        return Optional.empty();
    }
    /**
     * Returns all tenants with active subscriptions.
     * Used by scheduled jobs (VAT reminders, AR alerts) to notify all tenants.
     */
    List<TenantDetails> findAllActive();

}
