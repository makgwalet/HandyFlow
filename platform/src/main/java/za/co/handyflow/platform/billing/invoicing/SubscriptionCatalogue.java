package za.co.handyflow.platform.billing.invoicing;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.TierBillingFacade;
import za.co.handyflow.platform.admin.TierBillingFacade.Offer;
import za.co.handyflow.platform.billing.application.internal.TrialSettings;
import za.co.handyflow.platform.billing.invoicing.ChangeService.Money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** What HandyFlow sells, with list prices with and without VAT. The same for everyone, so it may be read without signing in. */
@Service
@RequiredArgsConstructor
public class SubscriptionCatalogue {

    static final String SEAT = BillingStateReader.SEAT, WORKER = BillingStateReader.WORKER;

    /** @param monthly null when the price is arranged with HandyFlow @param unit price of one more, or null */
    public record Tier(String code, String name, Money monthly, Money annual, String unitName, Money unit) {}

    /** @param reason why someone who has the other module may want this one, or null */
    public record Link(String key, String name, String reason) {}

    /** @param price lowest monthly price, or null when it is not decided yet @param priceFrom true when there are dearer tiers */
    public record Module(String key, String name, String shortName, String summary, String description, String icon, String colour, String category, String audience, String kind, int sortOrder,
                         Money price, boolean priceFrom, String needsTier, List<Tier> tiers, List<Link> needs, List<Link> worksWith) {}

    /** A HandyFlow plan. @param limits by metric; a metric that is missing has no limit @param seat price of one more person @param worker of one more active field worker */
    public record Plan(String code, String name, Money monthly, Money annual, Map<String, Integer> limits, Money seat, Money worker) {}

    public record View(String currency, String vatPercent, int trialDays, List<Module> modules, List<Plan> plans) {}

    private record LinkRow(String module, String other, String kind, String reason) {}

    private final JdbcTemplate jdbc;
    private final TierBillingFacade tiers;
    private final BillingStateReader reader;
    private final TrialSettings trial;
    private final InvoiceEngine engine;

    @Transactional(readOnly = true)
    public View view() {
        LocalDate today = engine.today();
        Map<String, List<Offer>> offers = tiers.offers(today).stream().collect(Collectors.groupingBy(Offer::moduleKey, LinkedHashMap::new, Collectors.toList()));
        List<LinkRow> links = jdbc.query("SELECT module_key, other_key, kind, reason FROM module_links ORDER BY module_key, other_key",
                (rs, i) -> new LinkRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)));
        Map<String, String> names = new LinkedHashMap<>();
        jdbc.query("SELECT key, COALESCE(short_name, name) FROM module_catalogue WHERE active AND is_active", (rs, i) -> names.put(rs.getString(1), rs.getString(2)));

        List<Module> modules = jdbc.query("""
                SELECT key, name, COALESCE(short_name, name) AS short_name, summary, description, icon, colour, category, audience, kind, sort_order, monthly_price, min_platform_tier
                  FROM module_catalogue WHERE active AND is_active ORDER BY sort_order, name
                """, (rs, i) -> {
            String key = rs.getString("key");
            boolean sold = "SOLD".equals(rs.getString("kind"));
            List<Tier> own = sold ? offers.getOrDefault(key, List.of()).stream().map(this::tier).toList() : List.of();
            BigDecimal flat = rs.getBigDecimal("monthly_price");
            List<BigDecimal> prices = !sold ? List.of() : offers.getOrDefault(key, List.of()).stream().map(Offer::monthly).filter(Objects::nonNull).sorted().toList();
            // A module that is added without a tier costs the flat price. Zero means that nobody decided a price yet, not that it is free.
            BigDecimal price = !sold ? null : flat != null && flat.signum() > 0 ? flat : prices.isEmpty() ? null : prices.get(0);
            return new Module(key, rs.getString("name"), rs.getString("short_name"), rs.getString("summary"), rs.getString("description"), rs.getString("icon"), rs.getString("colour"), rs.getString("category"),
                    rs.getString("audience"), rs.getString("kind"), rs.getInt("sort_order"), money(price), price != null && prices.stream().anyMatch(p -> p.compareTo(price) > 0), rs.getString("min_platform_tier"), own,
                    linksOf(key, "NEEDS", links, names), linksOf(key, "WORKS_WITH", links, names));
        });
        return new View("ZAR", reader.vatFraction().movePointRight(2).stripTrailingZeros().toPlainString(), trial.days(), modules, plans(offers, today));
    }

    private List<Plan> plans(Map<String, List<Offer>> offers, LocalDate today) {
        Map<String, Map<String, Integer>> limits = new LinkedHashMap<>();
        jdbc.query("SELECT DISTINCT ON (tier, metric) tier, metric, limit_value FROM usage_limits WHERE effective_from <= ? AND metric IN ('SEATS', 'INVOICES_ISSUED', 'QUOTES_ISSUED') ORDER BY tier, metric, version DESC",
                (rs, i) -> limits.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(rs.getString(2), rs.getInt(3)), today);
        return offers.getOrDefault(InvoiceLines.PLATFORM, List.of()).stream().map(o -> new Plan(o.tierCode(), o.tierName(), money(o.monthly()), money(o.annual()),
                limits.getOrDefault(o.tierCode(), Map.of()), unit(offers, SEAT, o.tierCode()), unit(offers, WORKER, o.tierCode()))).toList();
    }

    private Money unit(Map<String, List<Offer>> offers, String addOn, String tier) {
        return offers.getOrDefault(addOn, List.of()).stream().filter(o -> o.tierCode().equals(tier)).findFirst().map(o -> money(o.unitAmount())).orElse(null);
    }

    private Tier tier(Offer o) { return new Tier(o.tierCode(), o.tierName(), money(o.monthly()), money(o.annual()), o.unitName(), money(o.unitAmount())); }

    /** Works-with is true both ways; the reason belongs to the module that is looked at. */
    private static List<Link> linksOf(String key, String kind, List<LinkRow> links, Map<String, String> names) {
        Map<String, Link> out = new LinkedHashMap<>();
        for (LinkRow l : links) if (l.module().equals(key) && l.kind().equals(kind) && names.containsKey(l.other())) out.put(l.other(), new Link(l.other(), names.get(l.other()), l.reason()));
        if ("WORKS_WITH".equals(kind)) for (LinkRow l : links) if (l.other().equals(key) && names.containsKey(l.module())) out.putIfAbsent(l.module(), new Link(l.module(), names.get(l.module()), null));
        return out.values().stream().sorted(Comparator.comparing(Link::name)).toList();
    }

    private Money money(BigDecimal exVat) { return exVat == null ? null : Money.of(InvoiceMath.totals(exVat, reader.vatFraction()), null); }
}
