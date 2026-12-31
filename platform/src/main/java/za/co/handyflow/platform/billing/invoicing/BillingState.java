package za.co.handyflow.platform.billing.invoicing;

import za.co.handyflow.platform.admin.TierBillingFacade.Terms;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything that decides what a company is charged, read once. {@link InvoiceLines} works from this and nothing else.
 *
 * @param terms      agreed tier prices by module key in effect on the day asked about; 'platform' is the platform tier
 * @param seats      price of extra seats, null when none is approved or there is no platform tier
 * @param started    modules that started during a month and are not charged for those days yet
 * @param tierDeltas upgrade differences not charged yet
 * @param counted    units up to last month that are not on an invoice yet, only the ones that are charged
 */
public record BillingState(UUID tenantId, List<Held> modules, Map<String, Terms> terms, Units seats, Units workers, Discounts discounts,
                           List<Started> started, List<TierDelta> tierDeltas, BigDecimal vatFraction, List<Counted> counted) {

    public BillingState(UUID tenantId, List<Held> modules, Map<String, Terms> terms, Units seats, Units workers, Discounts discounts, List<Started> started, List<TierDelta> tierDeltas, BigDecimal vatFraction) {
        this(tenantId, modules, terms, seats, workers, discounts, started, tierDeltas, vatFraction, List.of());
    }

    /** A month's count of a module (V1547), with the price and the included number of that month. @param from first day of the month that the module was paid for */
    public record Counted(UUID id, String moduleKey, String name, String tierCode, String units, int used, int included, BigDecimal unitPrice, java.time.YearMonth month, LocalDate from) {}

    /** A module the company takes. @param price the catalogue price @param since the day it started; null when that is not known @param sold false for the free core and shared services */
    public record Held(String key, String name, BigDecimal price, boolean trial, LocalDate since, boolean sold, Discounts.Discount locked) {}

    /** @param used how many, whatever is included @param note said on the invoice, or null */
    public record Units(int used, Integer included, BigDecimal unitPrice, String note) {
        public Units(int used, Integer included, BigDecimal unitPrice) { this(used, included, unitPrice, null); }
    }

    /** @param full the price of the whole period, as it was when the module started @param locked the discount fixed on the module */
    public record Started(UUID id, String moduleKey, String name, String tierName, String tierCode, BigDecimal full, LocalDate from, LocalDate periodStart, LocalDate periodEnd,
                          Discounts.Discount locked) {}

    public record TierDelta(UUID id, String moduleKey, String tierName, BigDecimal amount, LocalDate from, LocalDate periodStart, LocalDate periodEnd) {}
}
