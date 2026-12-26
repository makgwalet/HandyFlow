package za.co.handyflow.platform.billing.invoicing;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Which discount a module gets. Owner's rule: the best single discount wins and none stack, decided for each module line (26 December 2026).
 * Discounts apply to modules, never to the platform tier, seats or workers.
 *
 * @param ladder   the volume steps from admin_volume_discounts
 * @param partners the partner agreements that cover this company today
 */
public record Discounts(List<Step> ladder, List<Partner> partners) {

    public record Step(int fromModules, BigDecimal pct) {}

    /** @param moduleKey null when the agreement covers every module */
    public record Partner(String name, BigDecimal pct, String moduleKey) {}

    public record Discount(BigDecimal pct, String source) {}

    public static final Discounts NONE = new Discounts(List.of(), List.of());

    /**
     * @param pricedModules how many modules the company pays for
     * @param locked        what was fixed when the module was taken, such as a code; null when nothing was
     * @return the highest percentage; on a tie the fixed one, then the partner's; null when there is none
     */
    public Discount best(String moduleKey, int pricedModules, Discount locked) {
        List<Discount> options = new ArrayList<>();
        // A volume discount is not fixed at activation: the ladder is read each time, so it follows the number of modules up and down.
        if (locked != null && locked.source() != null && !locked.source().startsWith("VOLUME")) options.add(locked);
        for (Partner p : partners) if (p.moduleKey() == null || p.moduleKey().equals(moduleKey)) options.add(new Discount(p.pct(), "PARTNERSHIP:" + p.name()));
        ladder.stream().filter(s -> s.fromModules() <= pricedModules).max((a, b) -> Integer.compare(a.fromModules(), b.fromModules()))
                .ifPresent(s -> options.add(new Discount(s.pct(), "VOLUME:" + pricedModules + " modules")));
        Discount best = null;
        for (Discount d : options) if (d.pct() != null && d.pct().signum() > 0 && (best == null || d.pct().compareTo(best.pct()) > 0)) best = d;
        return best;
    }
}
