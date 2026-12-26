package za.co.handyflow.platform.billing.domain.model;

import za.co.handyflow.platform.shared.EntitlementSnapshot;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The rows {@link EntitlementCalculator} works from. Nothing here comes from plan features, plan_modules or module_subscriptions.
 *
 * @param account null when the company has no subscription row
 */
public record EntitlementFacts(UUID tenantId, String tenantStatus, long version, Account account, List<ModuleRow> modules,
                               String usageTier, Map<String, EntitlementSnapshot.Limit> limits) {

    public record Account(SubscriptionStatus status, Instant pilotEndsAt, Instant pastDueSince, Instant periodEnd, Instant cancelledAt) {}

    /**
     * One tenant_modules row with its price.
     *
     * @param price         the company's approved or agreed tier price, otherwise the catalogue price
     * @param changeBooked  a different tier, or the end of this one, is booked for a later date
     * @param legacyAccess  the company had this module through its old plan (V1523)
     */
    public record ModuleRow(String key, String status, Instant trialEndsAt, Instant accessUntil, boolean legacyAccess,
                            BigDecimal price, String tier, boolean changeBooked) {}
}
