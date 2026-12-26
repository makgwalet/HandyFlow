package za.co.handyflow.platform.admin;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the billing engine needs from the price book: the prices a company has agreed to, upgrades not charged yet, and changing a tier.
 * The price book stays in admin; a price is only ever used once it was approved or agreed.
 */
public interface TierBillingFacade {

    /**
     * An agreed price.
     *
     * @param amount    for one whole period, units included @param quantity how many units were agreed, or null
     * @param periodEnd exclusive @param firstYear true while a yearly price is in its first year
     */
    record Terms(UUID subscriptionId, String moduleKey, String tierCode, String tierName, boolean annual, BigDecimal amount, String unitName, BigDecimal unitAmount,
                 Integer unitsIncluded, Integer quantity, LocalDate periodStart, LocalDate periodEnd, boolean firstYear) {}

    /** An upgrade difference not on an invoice yet. */
    record Owed(UUID subscriptionId, String moduleKey, String tierName, BigDecimal amount, LocalDate from, LocalDate periodStart, LocalDate periodEnd) {}

    /** @param perUnit price of one more @param included null when the number is kept elsewhere (seats: usage_limits) */
    record UnitPrice(BigDecimal perUnit, Integer included) {}

    /** @param kind NEW, UPGRADE, DOWNGRADE or SAME_TIER @param from the day it starts */
    record Change(String kind, LocalDate from) {}

    /**
     * A tier in the price book. Before VAT. Null amounts: no approved price, so a customer cannot choose it alone.
     *
     * @param unitName what one more costs {@code unitAmount}, after {@code unitsIncluded}
     */
    record Offer(String moduleKey, String tierCode, String tierName, BigDecimal monthly, BigDecimal annual, String unitName, BigDecimal unitAmount, Integer unitsIncluded) {}

    /** Every active tier of every module, lowest first, with the prices approved for a day. */
    List<Offer> offers(LocalDate on);

    /** Agreed prices in effect on a day, by module key. A yearly price is given with the year that holds {@code yearsAsOf}. */
    Map<String, Terms> termsOn(UUID tenantId, LocalDate on, LocalDate yearsAsOf);

    List<Owed> owed(UUID tenantId);

    void markCharged(Collection<UUID> subscriptionIds);

    void markNotCharged(Collection<UUID> subscriptionIds);

    /** The company's own agreed unit price for an add-on such as 'platform-seat', otherwise the approved price for the tier. Null when there is neither. */
    UnitPrice unitPrice(UUID tenantId, String addOnKey, String tierCode, LocalDate on);

    /**
     * Changes a tier the way a customer may. Refuses a tier with no approved price, because a customer cannot agree to one. An upgrade starts today,
     * a downgrade or a change between monthly and yearly when the current period ends. During a trial nothing is owed.
     */
    Change change(UUID tenantId, String moduleKey, String tierCode, boolean annual, LocalDate today, UUID by, String note);

    /**
     * A paying company started a module today: the days until the end of the month are to be charged once. Nothing is recorded when the company does
     * not pay yet, the module costs nothing, or today is already on an invoice (a module cancelled and taken back in the same month).
     */
    void moduleStarted(UUID tenantId, String moduleKey, LocalDate today);

    /** The day after the last day that is paid for: the end of the month, or of the year for a yearly price. */
    LocalDate paidUntil(UUID tenantId, String moduleKey, LocalDate today);

    /** Ends the agreed price on a day, a change waiting to start included. Nothing happens when there is none. */
    void end(UUID tenantId, String moduleKey, LocalDate endDate, String note);

    /** Takes back a change or an end that has not started yet. */
    void undoScheduled(UUID tenantId, String moduleKey, LocalDate today);
}
