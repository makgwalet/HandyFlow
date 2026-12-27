package za.co.handyflow.platform.fuel.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fuel.domain.model.FuelSettings;
import za.co.handyflow.platform.fuel.dto.ArrivalCheckDtos;
import za.co.handyflow.platform.fuel.dto.EligibilityDtos;
import za.co.handyflow.platform.fuel.dto.FuelSettingsDtos;
import za.co.handyflow.platform.fuel.dto.FuelWholesaleDtos;
import za.co.handyflow.platform.fuel.dto.PodDtos;
import za.co.handyflow.platform.fuel.dto.PushDtos;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fuel's settings, all kept in fuel_settings. A depot can have its own dip tolerance; FuelService asks for it. Switching the arrival check and the proof of delivery on is not
 * here: those go through Monitor, Pilot and Enforced in the module.
 */
@Component
@RequiredArgsConstructor
class FuelSettingsList implements SettingsContributor {

    static final String TOLERANCE_LITRES = "fuel.dips.tolerance_litres", TOLERANCE_PCT = "fuel.dips.tolerance_pct", SMS_LITRES = "fuel.dips.sms_litres", SMS_PCT = "fuel.dips.sms_pct";
    private static final Set<String> READ = Set.of("FUEL_READ"), NONE = Set.of();
    private static final String CONFIGURE = "FUEL_CONFIGURATION_MANAGE", MANAGE = "FUEL_MANAGE", BUY = "FUEL_PURCHASING_MANAGE";

    private final FuelSettingsService settings;
    private final FuelDipToleranceService dips;
    private final FuelEligibilityService eligibility;

    @Override public String module() { return "fuel"; }
    @Override public String title() { return "Fuel"; }

    @Override
    public List<Group> groups() {
        return List.of(
                group("orders", "Purchasing", null,
                        of("orders.supplier_approval", Type.YES_NO, "New suppliers must be approved by someone else before they can be ordered from", null, false, READ, CONFIGURE),
                        pct("orders.over_tolerance", "Supplier delivery tolerance", "How far over the litres ordered a receipt may go before it is refused.", FuelSettings.DEFAULT_TOLERANCE_PCT, READ, MANAGE).must().between(0, 10),
                        of("orders.alert_overdue", Type.YES_NO, "Tell the administrators when an order is past its expected date", null, false, READ, MANAGE, BUY),
                        of("orders.to_accounts_payable", Type.YES_NO, "Send approved supplier invoices to Accounts Payable", null, true, READ, MANAGE, BUY)),
                group("dips", "Tanks and dip tolerance", "A dip below the book by no more than this is normal measurement error: recorded, no alert. Empty: every shortfall alerts.",
                        litres(TOLERANCE_LITRES, "Tolerance", NONE).perBranch(), pctFull(TOLERANCE_PCT, "Tolerance, of the book", NONE).perBranch(),
                        litres(SMS_LITRES, "Also by SMS above", NONE).perBranch(), pctFull(SMS_PCT, "Also by SMS above, of the book", NONE).perBranch()),
                group("stock", "Stock and variances", null,
                        litres("fuel.stock.adjustment_limit", "Stock adjustments needing a second person", READ).between(new BigDecimal("0.001"), new BigDecimal("99999999")),
                        pctFull("fuel.stock.load_variance", "Load variance tolerance", READ),
                        of("stock.variance_review_days", Type.WHOLE, "Tell the administrators when a variance stays open", "Empty: no alert.", null, READ, MANAGE, BUY).between(1, 365).in("days")),
                group("forecourt", "Shifts and cash", null,
                        of("forecourt.cash_tolerance", Type.MONEY, "Cash tolerance", "A shift that is short or over by more needs a reason and a supervisor's review.", new BigDecimal("5"), READ, CONFIGURE).must().between(0, new BigDecimal("99999999")),
                        of("forecourt.separate_closer", Type.YES_NO, "The person who opens a shift cannot be the person who closes it", null, false, READ, CONFIGURE)),
                group("prices", "Prices", "A price outside these limits waits for approval. Empty: off.",
                        pct("prices.change_limit", "Price change needing approval", null, null, READ, CONFIGURE).between(new BigDecimal("0.01"), 9999), pct("prices.least_margin", "Lowest margin", "Over the latest purchase cost.", null, READ, CONFIGURE)
                                .between(new BigDecimal("0.01"), new BigDecimal("99.99"))),
                group("licences", "Licences", null,
                        of("licences.blocking", Type.CHOICES, "Licences that stop loading when expired", "For the legal entity that owns the loading depot.", List.of(), READ, CONFIGURE).from(new Choice("DISTRIBUTION", "Distribution"),
                                new Choice("OTHER", "Other"), new Choice("RETAIL", "Retail"), new Choice("STORAGE", "Storage"), new Choice("TRANSPORT", "Transport"), new Choice("WHOLESALE", "Wholesale"))),
                group("tankers", "Tankers and compartments", null,
                        of("tankers.need_rating", Type.YES_NO, "A compartment without a product rating is a review point on every allocation", null, false, READ, MANAGE, "FUEL_TRANSPORT_MANAGE"),
                        of("tankers.need_verified_cleaning", Type.YES_NO, "A cleaning counts only once its certificate is verified by someone else", null, false, READ, MANAGE, "FUEL_TRANSPORT_MANAGE")),
                group("deliveries", "Deliveries and proof", null,
                        of("deliveries.arrival_check_hours", Type.WHOLE, "An arrival check stays valid for", "Empty: " + FuelArrivalCheckPolicy.DEFAULT_FRESH_HOURS + " hours.", null, READ, CONFIGURE)
                                .between(FuelSettings.MIN_FRESH_HOURS, FuelSettings.MAX_FRESH_HOURS).in("hours"),
                        of("deliveries.without_receiver", Type.CHOICES, "Deliveries that may be completed without a receiver's name", null, List.of(), READ, CONFIGURE).from(new Choice("AFTER_HOURS_APPROVED", "After hours, approved"),
                                new Choice("AUTOMATED_RECEIVING", "Automated receiving"), new Choice("CONTACTLESS_AUTHORISED", "Contactless, authorised"), new Choice("UNATTENDED_SITE", "Unattended site")),
                        of("deliveries.overdue_minutes", Type.WHOLE, "A delivery is overdue after", null, 120, READ, CONFIGURE).must().between(15, 1440).in("minutes"),
                        of("deliveries.escalate_minutes", Type.WHOLE, "Then tell dispatch after", null, 60, READ, CONFIGURE).must().between(15, 1440).in("minutes")),
                group("drivers", "Drivers and app", null,
                        of("drivers.emergency_name", Type.TEXT, "Emergency contact", "Drivers see it on the home screen of the app.", null, READ, CONFIGURE).atMost(100),
                        of("drivers.emergency_phone", Type.PHONE, "Emergency number", null, null, READ, CONFIGURE).atMost(30),
                        of("drivers.offline_hours", Type.WHOLE, "Work done without signal is accepted for", "For drivers who sign in with email. For a staff number and PIN, see Team, Field workers.", 72, READ, CONFIGURE).must().between(1, 336).in("hours"),
                        of("drivers.clock_minutes", Type.WHOLE, "The phone's clock may be wrong by", null, 5, READ, CONFIGURE).must().between(0, 60).in("minutes")),
                group("costs", "Cost to serve", "Rates used to turn margin into net margin. Leave a rate at 0 to leave that cost out.",
                        rate("costs.driver_hour", Type.MONEY, "Driver cost per hour", "Wages plus on-costs for the time on a delivery."),
                        rate("costs.vehicle_km", Type.DECIMAL, "Vehicle cost per km", "In rand. Fuel, tyres, maintenance and depreciation, for the round trip."),
                        rate("costs.delivery", Type.MONEY, "Fixed cost per delivery", "Admin, paperwork, anything the same for every drop."),
                        pct("costs.overhead", "Overhead", "Of revenue: your share of rent, insurance and management.", BigDecimal.ZERO, READ, MANAGE).must().between(0, 100),
                        of("costs.trip_hours", Type.DECIMAL, "Typical trip", "Used when a delivery has no loading or delivery time.", FuelSettings.DEFAULT_TRIP_HOURS, READ, MANAGE).must().between(new BigDecimal("0.1"), 24).in("hours").decimals(2)),
                group("reports", "Shift dates in reports", null,
                        of("reports.provider_times", Type.YES_NO, "Date imported shifts by the times their provider reported", "Off: by the system's own closing time.", false, READ, CONFIGURE),
                        of("reports.time_zone", Type.TEXT, "Time zone that decides the day", "For example Africa/Johannesburg.", FuelShiftReportClock.DEFAULT_ZONE.getId(), READ, CONFIGURE).must().atMost(60)));
    }

    @Override
    public Map<String, Object> read(TenantId tenant) {
        FuelSettings s = settings.current(tenant);
        Map<String, Object> out = new HashMap<>();
        out.put("fuel.orders.supplier_approval", s.isRequireSupplierApproval()); out.put("fuel.orders.over_tolerance", s.getPoOverTolerancePct());
        out.put("fuel.orders.alert_overdue", s.isAlertOverduePurchaseOrders()); out.put("fuel.orders.to_accounts_payable", s.isSendInvoicesToAp());
        out.put(TOLERANCE_LITRES, s.getDipToleranceLitres()); out.put(TOLERANCE_PCT, s.getDipTolerancePct()); out.put(SMS_LITRES, s.getDipSmsLitres()); out.put(SMS_PCT, s.getDipSmsPct());
        out.put("fuel.stock.adjustment_limit", s.getAdjustmentThresholdLitres()); out.put("fuel.stock.load_variance", s.getVarianceTolerancePct()); out.put("fuel.stock.variance_review_days", s.getVarianceReviewDays());
        out.put("fuel.forecourt.cash_tolerance", s.getCashVarianceTolerance()); out.put("fuel.forecourt.separate_closer", s.isRequireSeparateCloser());
        out.put("fuel.prices.change_limit", s.getPriceChangeApprovalPct()); out.put("fuel.prices.least_margin", s.getMinMarginPct());
        out.put("fuel.licences.blocking", s.blockingActivities().stream().sorted().toList());
        out.put("fuel.tankers.need_rating", s.isRequireCompartmentRating()); out.put("fuel.tankers.need_verified_cleaning", s.isRequireVerifiedCleaning());
        out.put("fuel.deliveries.arrival_check_hours", s.getArrivalCheckFreshHours()); out.put("fuel.deliveries.without_receiver", s.allowedPodExceptions().stream().sorted().toList());
        out.put("fuel.deliveries.overdue_minutes", s.getOverdueGraceMinutes()); out.put("fuel.deliveries.escalate_minutes", s.getOverdueEscalationMinutes());
        out.put("fuel.drivers.emergency_name", s.getEmergencyContactName()); out.put("fuel.drivers.emergency_phone", s.getEmergencyContactPhone());
        out.put("fuel.drivers.offline_hours", s.getOfflineMaxAgeHours()); out.put("fuel.drivers.clock_minutes", s.getOfflineClockSkewMinutes());
        out.put("fuel.costs.driver_hour", s.getDriverCostPerHour()); out.put("fuel.costs.vehicle_km", s.getVehicleCostPerKm()); out.put("fuel.costs.delivery", s.getFixedCostPerDelivery());
        out.put("fuel.costs.overhead", s.getOverheadPctOfRevenue()); out.put("fuel.costs.trip_hours", s.getDefaultTripHours());
        out.put("fuel.reports.provider_times", s.isShiftReportUseProviderTimes());
        out.put("fuel.reports.time_zone", s.getReportTimezone() == null ? FuelShiftReportClock.DEFAULT_ZONE.getId() : s.getReportTimezone());
        return out;
    }

    @Override
    public Map<String, String> check(String group, Map<String, Object> v) {
        Map<String, String> out = new HashMap<>();
        switch (group) {
            case "fuel.dips" -> {
                below(v, SMS_LITRES, TOLERANCE_LITRES, out);
                below(v, SMS_PCT, TOLERANCE_PCT, out);
            }
            case "fuel.drivers" -> {
                boolean name = v.get("fuel.drivers.emergency_name") != null, phone = v.get("fuel.drivers.emergency_phone") != null;
                if (name != phone) out.put(name ? "fuel.drivers.emergency_phone" : "fuel.drivers.emergency_name", "Enter both a name and a number, or leave both empty: a driver must be able to ring it.");
            }
            case "fuel.reports" -> {
                try { java.time.ZoneId.of((String) v.get("fuel.reports.time_zone")); } catch (java.time.DateTimeException e) { out.put("fuel.reports.time_zone", "That time zone is not known. Use a name such as Africa/Johannesburg."); }
            }
            default -> { }
        }
        return out;
    }

    private static void below(Map<String, Object> v, String sms, String tolerance, Map<String, String> out) {
        if (v.get(sms) instanceof BigDecimal s && v.get(tolerance) instanceof BigDecimal t && s.compareTo(t) < 0) out.put(sms, "This must not be below the tolerance.");
    }

    @Override
    public void write(Write w) {
        TenantId t = w.tenant();
        FuelSettings now = settings.current(t);
        // The services of the module save several cards in one call, so what belongs to another card goes along as it is.
        switch (w.group()) {
            case "fuel.orders" -> {
                if (w.changed().contains("fuel.orders.supplier_approval")) controls(t, now, w.on("fuel.orders.supplier_approval"), now.getAdjustmentThresholdLitres(), now.getVarianceTolerancePct(), null, null, null, null, null);
                if (w.changed().contains("fuel.orders.over_tolerance")) settings.update(t, new FuelSettingsDtos.SettingsRequest(now.getDriverCostPerHour(), now.getVehicleCostPerKm(), now.getFixedCostPerDelivery(), now.getOverheadPctOfRevenue(),
                        now.getDefaultTripHours(), w.decimal("fuel.orders.over_tolerance")));
                if (w.changed().contains("fuel.orders.alert_overdue")) settings.updateAutomation(t, w.on("fuel.orders.alert_overdue"), now.getVarianceReviewDays());
                if (w.changed().contains("fuel.orders.to_accounts_payable")) settings.updateSendInvoicesToAp(t, w.on("fuel.orders.to_accounts_payable"));
            }
            case "fuel.dips" -> dips.save(t, w.decimal(TOLERANCE_LITRES), w.decimal(TOLERANCE_PCT), w.decimal(SMS_LITRES), w.decimal(SMS_PCT));
            case "fuel.stock" -> {
                if (w.changed().contains("fuel.stock.adjustment_limit") || w.changed().contains("fuel.stock.load_variance"))
                    controls(t, now, now.isRequireSupplierApproval(), w.decimal("fuel.stock.adjustment_limit"), w.decimal("fuel.stock.load_variance"), null, null, null, null, null);
                if (w.changed().contains("fuel.stock.variance_review_days")) settings.updateAutomation(t, now.isAlertOverduePurchaseOrders(), w.whole("fuel.stock.variance_review_days"));
            }
            case "fuel.forecourt" -> controls(t, now, now.isRequireSupplierApproval(), now.getAdjustmentThresholdLitres(), now.getVarianceTolerancePct(), w.decimal("fuel.forecourt.cash_tolerance"), w.on("fuel.forecourt.separate_closer"), null, null, null);
            case "fuel.prices" -> controls(t, now, now.isRequireSupplierApproval(), now.getAdjustmentThresholdLitres(), now.getVarianceTolerancePct(), null, null, orZero(w.decimal("fuel.prices.change_limit")), orZero(w.decimal("fuel.prices.least_margin")), null);
            case "fuel.licences" -> controls(t, now, now.isRequireSupplierApproval(), now.getAdjustmentThresholdLitres(), now.getVarianceTolerancePct(), null, null, null, null, w.list("fuel.licences.blocking"));
            case "fuel.tankers" -> eligibility.saveEligibilitySettings(t, new EligibilityDtos.EligibilitySettings(w.on("fuel.tankers.need_rating"), w.on("fuel.tankers.need_verified_cleaning")));
            case "fuel.deliveries" -> {
                settings.updateArrivalPolicy(t, new ArrivalCheckDtos.ArrivalPolicyRequest(w.whole("fuel.deliveries.arrival_check_hours"), now.isArrivalCheckEnforced()));
                settings.updatePodPolicy(t, new PodDtos.PodPolicyRequest(now.isPodPolicyEnforced(), w.list("fuel.deliveries.without_receiver")));
                settings.updateOverduePolicy(t, new PushDtos.OverduePolicy(w.whole("fuel.deliveries.overdue_minutes"), w.whole("fuel.deliveries.escalate_minutes")));
            }
            case "fuel.drivers" -> {
                settings.updateEmergencyContact(t, new FuelSettingsDtos.EmergencyContact(w.text("fuel.drivers.emergency_name"), w.text("fuel.drivers.emergency_phone")));
                settings.updateOfflinePolicy(t, new PushDtos.OfflinePolicy(w.whole("fuel.drivers.offline_hours"), w.whole("fuel.drivers.clock_minutes")));
            }
            case "fuel.costs" -> settings.update(t, new FuelSettingsDtos.SettingsRequest(w.decimal("fuel.costs.driver_hour"), w.decimal("fuel.costs.vehicle_km"), w.decimal("fuel.costs.delivery"), w.decimal("fuel.costs.overhead"),
                    w.decimal("fuel.costs.trip_hours"), now.getPoOverTolerancePct()));
            case "fuel.reports" -> settings.updateReportBasis(t, new FuelSettingsDtos.ReportBasis(w.on("fuel.reports.provider_times"), w.text("fuel.reports.time_zone")));
            default -> throw new IllegalStateException(w.group());
        }
    }

    /** Null for one of the last five leaves it as it is; the first three are always set. */
    private void controls(TenantId t, FuelSettings now, boolean supplier, BigDecimal adjustment, BigDecimal variance, BigDecimal cash, Boolean closer, BigDecimal change, BigDecimal margin, List<String> licences) {
        settings.updateControls(t, new FuelWholesaleDtos.ControlsRequest(supplier, adjustment, variance, cash, closer, change, margin, licences));
    }

    private static BigDecimal orZero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static Group group(String key, String title, String help, SettingDefinition... settings) { return new Group("fuel." + key, "", title, help, List.of(settings)); }
    private static SettingDefinition of(String key, Type type, String label, String help, Object standard, Set<String> read, String... write) {
        return SettingDefinition.of(key.startsWith("fuel.") ? key : "fuel." + key, type, label, help, standard, read, write);
    }
    private static SettingDefinition litres(String key, String label, Set<String> read) { return of(key, Type.DECIMAL, label, null, null, read, CONFIGURE).between(0, new BigDecimal("99999999")).in("litres").decimals(3); }
    private static SettingDefinition pct(String key, String label, String help, Object standard, Set<String> read, String... write) { return of(key, Type.PERCENT, label, help, standard, read, write).in("%"); }
    private static SettingDefinition pctFull(String key, String label, Set<String> read) { return pct(key, label, null, null, read, CONFIGURE).between(0, 100); }
    private static SettingDefinition rate(String key, Type type, String label, String help) { return of(key, type, label, help, BigDecimal.ZERO, READ, MANAGE).must().between(0, new BigDecimal("99999")); }
}
