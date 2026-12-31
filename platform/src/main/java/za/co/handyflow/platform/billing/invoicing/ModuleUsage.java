package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.TierBillingFacade.Offer;
import za.co.handyflow.platform.admin.TierBillingFacade.Terms;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Money;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.UsageMeter;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** How much a company uses of each module at this moment, what that will cost above its tier, and whether another tier would be cheaper. Shown and told, never acted on: HandyFlow does not change a tier, and nothing closes at a limit. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleUsage {

    static final String LEASE = "billing-usage-notices";

    /** @param monthly tier and extra units together, before discount @param saves how much less that is than now */
    public record Cheaper(String tierCode, String tierName, Money monthly, Money saves) {}

    /**
     * @param used     null when it could not be counted just now @param included null without a tier, or when the tier has no limit
     * @param unitPrice one more, a month; null when one more means the next tier @param extra what the units above the included number cost a month
     */
    public record Usage(String moduleKey, String name, String unit, String units, Integer used, Integer included, Integer percent, String tierName, Money unitPrice, Money extra, Cheaper cheaper) {}

    private final JdbcTemplate jdbc;
    private final TierBillingFacade tiers;
    private final BillingStateReader reader;
    private final UsageCounting counting;
    private final EmailService email;
    private final SchedulerLease lease;
    private final Clock clock;

    public List<Usage> of(UUID tenant) {
        LocalDate today = today();
        Map<String, Terms> terms = tiers.termsOn(tenant, today, today);
        List<Offer> offers = tiers.offers(today);
        List<Usage> out = new ArrayList<>();
        for (Map<String, Object> m : jdbc.queryForList("""
                SELECT t.module_key, COALESCE(c.short_name, c.name) AS name FROM tenant_modules t JOIN module_catalogue c ON c.key = t.module_key
                 WHERE t.tenant_id = ? AND (t.status = 'ACTIVE' OR (t.status = 'TRIAL' AND t.trial_ends_at > ?)) ORDER BY c.sort_order, c.name""", tenant, java.sql.Timestamp.from(clock.instant()))) {
            String key = (String) m.get("module_key");
            UsageMeter meter = counting.of(key);
            if (meter == null) continue;
            out.add(usage(key, (String) m.get("name"), meter, count(tenant, meter, today), terms.get(key), offers));
        }
        return out;
    }

    private Integer count(UUID tenant, UsageMeter meter, LocalDate today) {
        try { return meter.count(tenant, YearMonth.from(today)).quantity(); }
        catch (RuntimeException e) { log.warn("[BILLING] live usage of {} not counted for tenant={}: {}", meter.moduleKey(), tenant, e.getMessage()); return null; }
    }

    private Usage usage(String key, String name, UsageMeter meter, Integer used, Terms t, List<Offer> offers) {
        Integer included = t == null ? null : t.unitsIncluded();
        BigDecimal unit = UsageCounting.metered(t) ? t.unitAmount() : null;
        BigDecimal extra = unit == null || used == null ? null : unit.multiply(BigDecimal.valueOf(InvoiceMath.extra(used, included)));
        Cheaper cheaper = extra == null || t.annual() ? null : offers.stream().filter(o -> o.moduleKey().equals(key) && o.monthly() != null && !o.tierCode().equals(t.tierCode()))
                .filter(o -> o.unitAmount() != null || o.unitsIncluded() == null || used <= o.unitsIncluded())
                .map(o -> Map.entry(o, InvoiceMath.price(o.monthly(), o.unitAmount(), o.unitsIncluded(), used))).min(Map.Entry.comparingByValue())
                .filter(o -> o.getValue().compareTo(t.amount().add(extra)) < 0)
                .map(o -> new Cheaper(o.getKey().tierCode(), o.getKey().tierName(), money(o.getValue()), money(t.amount().add(extra).subtract(o.getValue())))).orElse(null);
        return new Usage(key, name, meter.unit(), meter.units(), used, included, used == null || included == null || included == 0 ? null : used * 100 / included, t == null ? null : t.tierName(),
                unit == null ? null : money(unit), extra == null || extra.signum() == 0 ? null : money(extra), cheaper);
    }

    /** What a tier would mean for what the company uses now, for the preview of a change. Null when the module is not counted. */
    ChangeService.Impact impact(UUID tenant, String module, String tier) {
        UsageMeter meter = counting.of(module);
        if (meter == null || tier == null) return null;
        Offer o = tiers.offers(today()).stream().filter(x -> x.moduleKey().equals(module) && x.tierCode().equals(tier)).findFirst().orElse(null);
        Integer used = count(tenant, meter, today());
        if (o == null || used == null) return null;
        BigDecimal extra = o.unitAmount() == null ? BigDecimal.ZERO : o.unitAmount().multiply(BigDecimal.valueOf(InvoiceMath.extra(used, o.unitsIncluded())));
        return new ChangeService.Impact("UNITS", used, o.unitsIncluded(), meter.units(), extra.signum() == 0 ? null : money(extra));
    }

    // ── Telling the company at 80, 90 and 100% ───────────────────────────────────

    @Scheduled(cron = "0 20 7 * * *", zone = "Africa/Johannesburg")
    public void scheduled() { lease.runExclusively(LEASE, Duration.ofHours(1), this::tell); }

    /** Once for each step, module and month. @return how many companies were written to */
    public int tell() {
        String period = YearMonth.from(today()).toString();
        int n = 0;
        for (Map<String, Object> c : jdbc.queryForList("""
                SELECT DISTINCT t.id, t.name, COALESCE(NULLIF(t.billing_email, ''), t.email) AS email FROM tenants t JOIN subscriptions s ON s.tenant_id = t.id AND s.status IN ('ACTIVE', 'PAST_DUE')
                  JOIN tenant_module_subscriptions m ON m.tenant_id = t.id AND m.units_included IS NOT NULL AND m.quantity IS NULL AND m.effective_from <= ? AND (m.effective_to IS NULL OR m.effective_to > ?)""", today(), today())) {
            UUID tenant = (UUID) c.get("id");
            try {
                List<String> lines = new ArrayList<>();
                for (Usage u : of(tenant)) {
                    int level = u.percent() == null ? 0 : u.percent() >= 100 ? 100 : u.percent() >= 90 ? 90 : u.percent() >= 80 ? 80 : 0;
                    if (level > 0 && jdbc.update("INSERT INTO billing_usage_notices (tenant_id, module_key, period, level, used, included) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING", tenant, u.moduleKey(), period, level, u.used(), u.included()) > 0)
                        lines.add(sentence(u));
                }
                if (lines.isEmpty()) continue;
                String text = "Hi,\n\nThis is what " + c.get("name") + " uses in HandyFlow:\n\n" + String.join("\n\n", lines) + "\n\nNothing is closed or blocked when you reach a number, and we never change your tier without you. You see the details in HandyFlow under Billing, Usage.";
                email.send((String) c.get("email"), "Your HandyFlow usage", EmailTemplates.plain(text));
                n++;
            } catch (RuntimeException e) {
                log.error("[BILLING] usage notice for tenant={} failed", tenant, e);
            }
        }
        return n;
    }

    static String sentence(Usage u) {
        String s = u.name() + ": " + u.used() + " " + (u.used() == 1 ? u.unit() : u.units()) + ", " + u.included() + " included in " + u.tierName() + ".";
        if (u.unitPrice() != null) s += " Each one above that costs R" + u.unitPrice().incVat() + " a month incl. VAT, counted at the end of the month.";
        else if (u.used() >= u.included()) s += " If you need more, look at the next tier.";
        if (u.cheaper() != null) s += " The tier " + u.cheaper().tierName() + " would cost R" + u.cheaper().saves().incVat() + " less a month incl. VAT.";
        return s;
    }

    private Money money(BigDecimal exVat) { return Money.of(InvoiceMath.totals(exVat, reader.vatFraction()), null); }

    private LocalDate today() { return LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE); }
}
