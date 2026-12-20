package za.co.handyflow.platform.fleet.domain.model;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * What each Fleet plan includes and how the vehicle meter reads (audit section 9). Pure.
 * <ul>
 *   <li>A tenant with no tier assigned is {@link Tier#UNTIERED}: unlimited, so nothing changes for anyone until an administrator
 *       assigns a tier, and enforcement is off until it is switched on.</li>
 *   <li>The meter counts active powered vehicles and non-powered assets (trailers and implements) separately. Only the powered
 *       count has a cap, and only adding a new vehicle is ever refused.</li>
 *   <li>Never tiered, never refused, in any mode: trip end, inspections, fuel log, accidents and theft reports, defects, the
 *       compliance alerts and trip-start checks, the SARS logbook, exports and tenant isolation.</li>
 * </ul>
 */
public final class FleetEntitlementRules {
    private FleetEntitlementRules() {}

    public static final String MODULE_KEY = "fleet";
    /** A tenant that has any tier under this key has bought the telematics add-on. */
    public static final String TELEMATICS_ADD_ON_KEY = "fleet-telematics";

    public enum Tier {
        STARTER(15, EnumSet.noneOf(Feature.class)),
        PROFESSIONAL(Integer.MAX_VALUE, EnumSet.of(Feature.TYRES_BATTERIES, Feature.FINES)),
        ENTERPRISE(Integer.MAX_VALUE, EnumSet.allOf(Feature.class)),
        UNTIERED(Integer.MAX_VALUE, EnumSet.allOf(Feature.class));

        private final int poweredCap;
        private final Set<Feature> features;

        Tier(int poweredCap, Set<Feature> features) { this.poweredCap = poweredCap; this.features = features; }

        public int poweredCap() { return poweredCap; }
        public boolean unlimited() { return poweredCap == Integer.MAX_VALUE; }
        public String label() { return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT); }
    }

    /** Things a plan adds, checked when something new is created. Telematics is also on every plan that has the add-on. Trailers, implements, hour meters and driver scoring are on every plan. */
    public enum Feature {
        TYRES_BATTERIES("Tyres and batteries"), FINES("Fines and AARTO"), TELEMATICS("Tracking set-up (devices, keys, geofences)");
        private final String label;
        Feature(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** How full the powered-vehicle count is. */
    public enum Level { OK, NOTICE, WARNING, AT_LIMIT, UNLIMITED }

    public enum Mode {
        OFF, REPORT, ENFORCE;
        public static Mode of(String s) {
            if (s == null) return OFF;
            return switch (s.trim().toLowerCase(Locale.ROOT)) { case "enforce", "on", "true" -> ENFORCE; case "report" -> REPORT; default -> OFF; };
        }
    }

    /** The tier for a stored code; blank or unknown means no tier, which is unlimited. */
    public static Tier tier(String code) {
        if (code == null || code.isBlank()) return Tier.UNTIERED;
        try { return Tier.valueOf(code.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return Tier.UNTIERED; }
    }

    public static boolean allows(Tier tier, Feature feature, boolean telematicsAddOn) {
        if (feature == Feature.TELEMATICS && telematicsAddOn) return true;
        return tier.features.contains(feature);
    }

    /** Why this feature isn't on the plan, or null when it is. */
    public static String featureProblem(Tier tier, Feature feature, boolean telematicsAddOn) {
        if (allows(tier, feature, telematicsAddOn)) return null;
        String how = feature == Feature.TELEMATICS ? "Add the tracking add-on or upgrade the plan to use it." : "Upgrade the plan to use it.";
        return feature.label() + " is not included in the " + tier.label() + " plan. " + how;
    }

    /** Why {@code adding} more powered vehicles won't fit, or null when they do. */
    public static String vehicleProblem(Tier tier, long used, long adding) {
        if (adding <= 0 || tier.unlimited() || used + adding <= tier.poweredCap()) return null;
        return "The " + tier.label() + " plan allows " + tier.poweredCap() + " active vehicles and you have " + used
                + (adding == 1 ? "." : ", so " + adding + " more won't fit.")
                + " Retire or sell a vehicle you no longer run, or upgrade the plan. Existing vehicles, trips, inspections and reports are not affected.";
    }

    /** 80% is a notice, 90% a warning, a full count is at the limit. A plan with no cap is unlimited. */
    public static Level level(Tier tier, long used) {
        if (tier.unlimited()) return Level.UNLIMITED;
        long cap = tier.poweredCap();
        if (used >= cap) return Level.AT_LIMIT;
        if (used * 100 >= cap * 90) return Level.WARNING;
        if (used * 100 >= cap * 80) return Level.NOTICE;
        return Level.OK;
    }

    /** One line for the plan card, or null when there is nothing to say. */
    public static String levelMessage(Tier tier, long used) {
        return switch (level(tier, used)) {
            case AT_LIMIT -> "You are using all " + tier.poweredCap() + " vehicles on the " + tier.label() + " plan. You cannot add another until you retire one or upgrade.";
            case WARNING -> used + " of " + tier.poweredCap() + " vehicles used (90% or more). Plan an upgrade before you add more.";
            case NOTICE -> used + " of " + tier.poweredCap() + " vehicles used (80% or more).";
            default -> null;
        };
    }
}
