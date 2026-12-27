package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.domain.model.FuelComplianceItem;
import za.co.handyflow.platform.fuel.domain.model.FuelDivision;
import za.co.handyflow.platform.shared.Measure;
import za.co.handyflow.platform.shared.Measure.Good;
import za.co.handyflow.platform.shared.Measure.Kind;
import za.co.handyflow.platform.shared.Measure.Period;
import za.co.handyflow.platform.shared.Measure.Scope;
import za.co.handyflow.platform.shared.Measure.Shown;
import za.co.handyflow.platform.shared.Measure.Sum;
import za.co.handyflow.platform.shared.Measure.Unit;
import za.co.handyflow.platform.shared.MeasureSource;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The Fuel measures of audit tab 7. A person who may see some depots sees those depots in every one of them. */
@Component
@RequiredArgsConstructor
public class FuelMeasures implements MeasureSource {

    private static final String READ = "FUEL_READ";
    private static final String PRODUCT = "initcap(replace(%s, '_', ' '))";

    private final FuelScopeService scopes;
    private final FuelDivisionGuard divisions;
    private final JdbcTemplate jdbc;
    /** Asked for when it is needed: it hangs together with most of the module. */
    private final ObjectProvider<FuelService> fuel;

    @Override
    public Set<UUID> places(TenantId tenant, UUID person, Measure measure) { return MeasureSource.limit(scopes.scopeOf(tenant, person).depotIds()); }

    /** Loads and load differences belong to the companies that deliver. The same rule as for the pages and addresses of those. */
    @Override
    public boolean used(TenantId tenant, UUID person, Measure measure) {
        String page = switch (measure.key) { case "fuel.loads-late" -> "/deliveries"; case "fuel.unexplained-variance" -> "/variances"; default -> null; };
        if (page == null) return true;
        Set<FuelDivision> needed = FuelDivisionRules.requirementFor(FuelDivisionRules.PREFIX + page);
        if (needed.isEmpty()) return true;
        Set<FuelDivision> active = divisions.activeDivisions(tenant);
        return needed.stream().anyMatch(active::contains) && scopes.scopeOf(tenant, person).allowsAnyOf(needed);
    }

    @Override
    public List<Measure> measures() {
        return List.of(
                new Measure("fuel.loads-late", "Loads late").question("Which loads should have been delivered by now?").rank(10)
                        .is(Kind.OPERATIONAL, Unit.COUNT, Period.NOW, Scope.DEPOT, Sum.COUNT, Good.LESS).needs(READ).oldestFirst().screen("/fuel/deliveries")
                        .source("Deliveries that are planned or on the road", "Counted once the planned time and the company's grace time have passed")
                        .parts("State")
                        .rows("""
                            SELECT d.id::text AS row_id, (d.scheduled_at::timestamptz AT TIME ZONE :zone)::date AS day, t.depot_id AS place,
                                   CASE d.status WHEN 'IN_TRANSIT' THEN 'On the road' ELSE 'Not loaded yet' END AS part, d.litres_ordered AS a, NULL::numeric AS b, '/fuel/deliveries/' || d.id AS link,
                                   d.scheduled_at::timestamptz AS planned, COALESCE(c.name, 'No customer') AS customer, p.name AS depot, d.litres_ordered AS litres, d.driver_name AS driver
                              FROM fuel_deliveries d JOIN fuel_tanks t ON t.id = d.tank_id LEFT JOIN fuel_depots p ON p.id = t.depot_id LEFT JOIN customers c ON c.id = d.customer_id
                             WHERE d.tenant_id = :tenant AND d.deleted_at IS NULL AND d.status IN ('SCHEDULED', 'IN_TRANSIT')
                               AND d.scheduled_at::timestamptz + make_interval(mins => COALESCE((SELECT s.overdue_grace_minutes FROM fuel_settings s WHERE s.tenant_id = :tenant), %d)) <= :now""".formatted(FuelOverduePolicy.DEFAULT_GRACE_MINUTES))
                        .recorded("SELECT 1 FROM fuel_deliveries d JOIN fuel_tanks t ON t.id = d.tank_id WHERE d.tenant_id = :tenant AND d.deleted_at IS NULL AND {in:t.depot_id}", "No data yet. Plan a delivery first")
                        .column("planned", "Planned", Shown.MOMENT).column("customer", "Customer", Shown.TEXT).column("depot", "Depot", Shown.TEXT).column("litres", "Litres", Shown.NUMBER).column("driver", "Driver", Shown.TEXT),

                new Measure("fuel.days-of-cover", "Tank days of cover").question("Which tank runs empty first?").rank(20)
                        .is(Kind.OPERATIONAL, Unit.DAYS, Period.NOW, Scope.DEPOT, Sum.SMALLEST_A, Good.MORE).needs(READ).screen("/fuel/tanks")
                        .source("Tanks and the stock ledger", "Litres in the tank divided by what left it each day in the last 30 days. The figure is the lowest of all tanks. A tank counts after a week of use")
                        .parts("Product")
                        .rows(this::cover)
                        .recorded(null, "No data yet. A tank needs a week of fuel going out")
                        .column("tank", "Tank", Shown.TEXT).column("depot", "Depot", Shown.TEXT).column("litres", "Litres now", Shown.NUMBER).column("daily", "Litres a day", Shown.NUMBER).column("cover", "Days of cover", Shown.NUMBER).column("empty_on", "Empty on", Shown.DAY),

                new Measure("fuel.margin", "Margin a litre").question("What do we earn on a litre of each product?").rank(30)
                        .is(Kind.FINANCIAL, Unit.RAND_A_LITRE, Period.RANGE, Scope.DEPOT, Sum.A_PER_B, Good.MORE).needs("FUEL_MARGIN_READ").heavy().screen("/fuel/margin")
                        .source("Delivered loads and sold dispatches", "The price less the cost of the fuel at that moment, divided by the litres. What has no price or no cost is left out")
                        .parts("Product")
                        .rows("""
                            SELECT d.id::text AS row_id, (d.delivered_at::timestamptz AT TIME ZONE :zone)::date AS day, t.depot_id AS place, %s AS part,
                                   d.total_amount - d.cost_per_litre_at_sale * d.litres_delivered AS a, d.litres_delivered AS b, '/fuel/deliveries/' || d.id AS link,
                                   'Delivery' AS what, t.name AS tank, d.litres_delivered AS litres, d.total_amount AS sales, d.cost_per_litre_at_sale * d.litres_delivered AS cost, d.total_amount - d.cost_per_litre_at_sale * d.litres_delivered AS margin
                              FROM fuel_deliveries d JOIN fuel_tanks t ON t.id = d.tank_id
                             WHERE d.tenant_id = :tenant AND d.status = 'DELIVERED' AND d.deleted_at IS NULL AND d.delivered_at >= :start AND d.delivered_at < :end
                               AND d.cost_per_litre_at_sale IS NOT NULL AND d.total_amount IS NOT NULL AND d.litres_delivered IS NOT NULL
                            UNION ALL
                            SELECT d.id::text, (d.dispatched_at::timestamptz AT TIME ZONE :zone)::date, t.depot_id, %s,
                                   (d.price_per_litre - d.cost_per_litre_at_sale) * d.litres_dispensed, d.litres_dispensed, '/fuel/dispatches',
                                   'Dispatch', t.name, d.litres_dispensed, d.price_per_litre * d.litres_dispensed, d.cost_per_litre_at_sale * d.litres_dispensed, (d.price_per_litre - d.cost_per_litre_at_sale) * d.litres_dispensed
                              FROM fuel_dispatches d JOIN fuel_tanks t ON t.id = d.tank_id
                             WHERE d.tenant_id = :tenant AND d.deleted_at IS NULL AND d.reversed_at IS NULL AND d.dispatched_at >= :start AND d.dispatched_at < :end
                               AND d.price_per_litre IS NOT NULL AND d.cost_per_litre_at_sale IS NOT NULL""".formatted(PRODUCT.formatted("d.fuel_type"), PRODUCT.formatted("t.fuel_type")))
                        .recorded("SELECT 1 WHERE FALSE", "No data yet. Nothing was sold with a known cost in this period")
                        .column("what", "What", Shown.TEXT).column("tank", "Tank", Shown.TEXT).column("part", "Product", Shown.TEXT).column("litres", "Litres", Shown.NUMBER).column("sales", "Sales", Shown.MONEY).column("cost", "Cost", Shown.MONEY).column("margin", "Margin", Shown.MONEY),

                new Measure("fuel.loss-gain", "Loss and gain").question("At which site do we lose or gain fuel?").rank(40)
                        .is(Kind.MANAGEMENT, Unit.LITRES, Period.RANGE, Scope.DEPOT, Sum.A, Good.MORE).needs(READ).screen("/fuel/stock")
                        .source("Dip readings", "Litres measured less litres in the books, added up. Below zero is a loss")
                        .parts("Depot")
                        .rows("""
                            SELECT r.id::text AS row_id, (r.read_at::timestamptz AT TIME ZONE :zone)::date AS day, t.depot_id AS place, COALESCE(p.name, 'No depot') AS part, r.variance_litres AS a, NULL::numeric AS b, '/fuel/stock' AS link,
                                   r.read_at::timestamptz AS measured, t.name AS tank, r.calculated_litres AS books, r.actual_litres AS actual, r.variance_litres AS difference, r.read_by AS person
                              FROM fuel_dip_readings r JOIN fuel_tanks t ON t.id = r.tank_id LEFT JOIN fuel_depots p ON p.id = t.depot_id
                             WHERE r.tenant_id = :tenant AND r.variance_litres IS NOT NULL AND r.read_at >= :start AND r.read_at < :end""")
                        .recorded("SELECT 1 WHERE FALSE", "No data yet. No tank was dipped in this period")
                        .column("measured", "Measured", Shown.MOMENT).column("part", "Depot", Shown.TEXT).column("tank", "Tank", Shown.TEXT).column("books", "In the books", Shown.NUMBER).column("actual", "Measured litres", Shown.NUMBER).column("difference", "Difference", Shown.NUMBER).column("person", "By", Shown.TEXT),

                new Measure("fuel.unexplained-variance", "Unexplained load differences").question("Which loads arrived short or long, without a reason yet?").rank(50)
                        .is(Kind.COMPLIANCE, Unit.COUNT, Period.NOW, Scope.DEPOT, Sum.COUNT, Good.LESS).needs(READ, "FUEL_VARIANCE_REVIEW").oldestFirst().screen("/fuel/variances")
                        .source("Load variances", "Loads that differ more than the company allows and that nobody has explained or written off")
                        .parts("State")
                        .rows("""
                            SELECT v.id::text AS row_id, (v.detected_at AT TIME ZONE :zone)::date AS day, t.depot_id AS place, CASE v.status WHEN 'OPEN' THEN 'Nobody looks at it' ELSE 'Being looked at' END AS part,
                                   v.variance_litres AS a, NULL::numeric AS b, '/fuel/variances' AS link, v.detected_at AS found, COALESCE(c.name, 'No customer') AS customer, p.name AS depot, v.loaded_litres AS loaded, v.delivered_litres AS delivered, v.variance_litres AS difference
                              FROM fuel_delivery_variances v JOIN fuel_deliveries d ON d.id = v.delivery_id JOIN fuel_tanks t ON t.id = d.tank_id LEFT JOIN fuel_depots p ON p.id = t.depot_id LEFT JOIN customers c ON c.id = d.customer_id
                             WHERE v.tenant_id = :tenant AND v.status IN ('OPEN', 'INVESTIGATING')""")
                        .recorded("SELECT 1 FROM fuel_deliveries d JOIN fuel_tanks t ON t.id = d.tank_id WHERE d.tenant_id = :tenant AND d.loaded_litres IS NOT NULL AND d.litres_delivered IS NOT NULL AND {in:t.depot_id}", "No data yet. No load was measured at both ends")
                        .column("found", "Found", Shown.MOMENT).column("customer", "Customer", Shown.TEXT).column("depot", "Depot", Shown.TEXT).column("loaded", "Loaded", Shown.NUMBER).column("delivered", "Delivered", Shown.NUMBER).column("difference", "Difference", Shown.NUMBER),

                new Measure("fuel.permits-expiring", "Permits expiring").question("Which permits and certificates end within %d days, or have ended?".formatted(FuelComplianceItem.WARN_DAYS)).rank(60)
                        .is(Kind.COMPLIANCE, Unit.COUNT, Period.NOW, Scope.DEPOT, Sum.COUNT, Good.LESS).needs(READ).oldestFirst().screen("/fuel/compliance")
                        .source("Fuel compliance items", "Licences, inspections, certificates and insurance whose last day is near or behind us")
                        .parts("State", "Ended", "Ends soon")
                        .rows("""
                            SELECT i.id::text AS row_id, i.expires_on AS day, COALESCE(i.depot_id, CASE i.subject_type WHEN 'DEPOT' THEN i.subject_id WHEN 'TANK' THEN t.depot_id END) AS place,
                                   CASE WHEN i.expires_on < :today THEN 'Ended' ELSE 'Ends soon' END AS part, NULL::numeric AS a, NULL::numeric AS b, '/fuel/compliance' AS link,
                                   i.title AS title, initcap(i.item_type) AS kind, i.reference_no AS reference, COALESCE(i.subject_label, 'Company') AS subject, i.expires_on AS last_day
                              FROM fuel_compliance_items i LEFT JOIN fuel_tanks t ON i.subject_type = 'TANK' AND t.id = i.subject_id
                             WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND i.expires_on <= :today + %d""".formatted(FuelComplianceItem.WARN_DAYS))
                        .recorded("""
                            SELECT 1 FROM fuel_compliance_items i LEFT JOIN fuel_tanks t ON i.subject_type = 'TANK' AND t.id = i.subject_id
                             WHERE i.tenant_id = :tenant AND i.deleted_at IS NULL AND {in:COALESCE(i.depot_id, CASE i.subject_type WHEN 'DEPOT' THEN i.subject_id WHEN 'TANK' THEN t.depot_id END)}""", "No data yet. Add your licences and certificates first")
                        .column("last_day", "Last day", Shown.DAY).column("title", "Name", Shown.TEXT).column("kind", "Kind", Shown.TEXT).column("reference", "Number", Shown.TEXT).column("subject", "For", Shown.TEXT));
    }

    /** The forecast of the Tanks page itself, so this figure is the one that people see there. */
    private List<Map<String, Object>> cover(TenantId tenant, LocalDate today, Set<UUID> places) {
        Map<UUID, Map<String, Object>> tanks = new HashMap<>();
        for (Map<String, Object> t : jdbc.queryForList("SELECT t.id, t.name, t.fuel_type, t.current_litres, t.depot_id, p.name AS depot FROM fuel_tanks t LEFT JOIN fuel_depots p ON p.id = t.depot_id WHERE t.tenant_id = ? AND t.deleted_at IS NULL", tenant.getValue()))
            if (places == null || t.get("depot_id") != null && places.contains((UUID) t.get("depot_id"))) tanks.put((UUID) t.get("id"), t);
        if (tanks.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (var f : fuel.getObject().getUtilizationForecasts(tenant, new HashSet<>(tanks.keySet()))) {
            Map<String, Object> t = tanks.getOrDefault(f.tankId(), Collections.emptyMap());
            if (f.daysUntilEmpty() == null || t.isEmpty()) continue;
            Map<String, Object> r = new HashMap<>();
            r.put("row_id", f.tankId().toString()); r.put("day", today); r.put("place", t.get("depot_id"));
            String product = String.valueOf(t.get("fuel_type"));
            r.put("part", product.charAt(0) + product.substring(1).toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
            r.put("a", java.math.BigDecimal.valueOf(f.daysUntilEmpty())); r.put("link", "/fuel/tanks/" + f.tankId());
            r.put("tank", t.get("name")); r.put("depot", t.get("depot")); r.put("litres", t.get("current_litres")); r.put("daily", f.avgDailyLitres()); r.put("cover", f.daysUntilEmpty()); r.put("empty_on", f.projectedEmptyDate());
            out.add(r);
        }
        return out;
    }
}
