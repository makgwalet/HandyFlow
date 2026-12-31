package za.co.handyflow.platform.billing.invoicing;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.TierBillingFacade.Terms;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.SeatCount;
import za.co.handyflow.platform.shared.UsageMeter;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * {@link SeatCount}: a person with a seat in a module that charges for seats, and that the company pays for, is not a platform seat as well.
 * <ul>
 * <li>The module must be paid on a tier: in a trial, at R0 or at a flat price without a tier nobody's seat is paid for.</li>
 * <li>Never more people than are paid for: a tier with 30 seats and no price for one more covers 30.</li>
 * <li>Somebody with a seat in two modules is left out once; each module still charges its own seat.</li>
 * <li>It gives no rights. What a person may do comes from the role only.</li>
 * </ul>
 */
@Component
public class PlatformSeats implements SeatCount {

    private static final String PAID_SQL = "SELECT module_key FROM tenant_modules WHERE tenant_id = ? AND (status = 'ACTIVE' OR (status = 'CANCELLED' AND access_until > ?))";

    private final JdbcTemplate jdbc;
    private final TierBillingFacade tiers;
    private final List<UsageMeter> meters;
    private final Clock clock;

    public PlatformSeats(JdbcTemplate jdbc, TierBillingFacade tiers, List<UsageMeter> meters, Clock clock) {
        this.jdbc = jdbc; this.tiers = tiers; this.clock = clock;
        this.meters = meters.stream().filter(UsageMeter::seats).toList();
    }

    @Override
    public Seats now(UUID tenant) { return of(tenant, LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE)); }

    /** For the invoice of a month the people counted at the end of the month before are used, so that a recruiter is not a platform seat on the 1st because nobody has worked yet. Without that count: as it is now. */
    Seats of(UUID tenant, LocalDate on) {
        Set<UUID> active = new HashSet<>(jdbc.queryForList("SELECT id FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND member_type <> 'WORKER'", UUID.class, tenant));
        Set<UUID> covered = new HashSet<>();
        Map<String, Integer> by = new LinkedHashMap<>();
        if (meters.isEmpty()) return new Seats(active.size(), 0, by);
        Map<String, Terms> terms = tiers.termsOn(tenant, on, on);
        List<String> paid = jdbc.queryForList(PAID_SQL, String.class, tenant, java.sql.Timestamp.from(clock.instant()));
        for (UsageMeter m : meters) {
            Terms t = terms.get(m.moduleKey());
            if (t == null || t.amount().signum() <= 0 || !paid.contains(m.moduleKey())) continue;
            Set<UUID> people = new TreeSet<>(seated(tenant, m, YearMonth.from(on)));
            people.retainAll(active);
            List<UUID> own = people.stream().limit(paidFor(t)).toList();
            if (own.isEmpty()) continue;
            by.put(m.moduleKey(), own.size());
            covered.addAll(own);
        }
        return new Seats(active.size(), covered.size(), by);
    }

    /** How many seats the company pays for in this module. */
    private static long paidFor(Terms t) {
        if (t.quantity() != null) return Math.max(t.quantity(), t.unitsIncluded() == null ? 0 : t.unitsIncluded());   // a number was agreed
        if (t.unitAmount() != null || t.unitsIncluded() == null) return Long.MAX_VALUE;                              // one more is charged, or there is no limit
        return t.unitsIncluded();
    }

    private Collection<UUID> seated(UUID tenant, UsageMeter m, YearMonth month) {
        List<Set<UUID>> kept = jdbc.query("SELECT counted FROM billing_meter_readings WHERE tenant_id = ? AND meter = ? AND period = ? AND counted IS NOT NULL",
                (rs, i) -> Set.of((UUID[]) rs.getArray(1).getArray()), tenant, UsageCounting.meter(m.moduleKey()), month.minusMonths(1).toString());
        return kept.isEmpty() ? m.count(tenant, month).records() : kept.get(0);
    }
}
