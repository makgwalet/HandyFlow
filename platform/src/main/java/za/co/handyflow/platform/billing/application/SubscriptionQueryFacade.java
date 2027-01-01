package za.co.handyflow.platform.billing.application;

import za.co.handyflow.platform.billing.api.PlanResponse;
import za.co.handyflow.platform.billing.api.SubscriptionResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;

public interface SubscriptionQueryFacade {
    /** How many days a new company's free trial lasts. */
    int getTrialDays();

    SubscriptionResponse getSubscription(TenantId tenantId);

    /**
     * The state of the company's subscription, or empty while it has none: at a sign-up it is made only after the company is saved.
     * Use this, not {@link #getSubscription} in a try and catch, inside another transaction: an exception that crosses this service marks the
     * caller's transaction for rollback, and catching it does not take that back.
     */
    Optional<String> findStatus(TenantId tenantId);

    /** What people call these modules, in the order given. A key the catalogue does not know stays as it is. */
    List<String> moduleNames(List<String> keys);

    List<PlanResponse> getAvailablePlans();
    int getMaxUsers(TenantId tenantId);
}