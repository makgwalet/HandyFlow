package za.co.handyflow.platform.catalogue.domain.model;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * What each Catalogue tier includes (SKU cap, features, how many price lists and channels). A tenant with no tier assigned
 * is {@link Tier#UNTIERED}: unlimited, so nothing changes for anyone until an administrator assigns a tier.
 * Never tiered: tenant isolation, history, exporting your own data, VAT correctness.
 */
public final class EntitlementRules {
    private EntitlementRules() {}

    public static final String MODULE_KEY = "catalogue";

    public enum Tier {
        CORE(500, 1, 0, EnumSet.noneOf(Feature.class)),
        GROWTH(5_000, 3, 0, EnumSet.of(Feature.VARIANTS, Feature.BUNDLES, Feature.BULK_CHANGE, Feature.DOCUMENTS, Feature.PRICE_LISTS)),
        BUSINESS(25_000, Integer.MAX_VALUE, 2, EnumSet.of(Feature.VARIANTS, Feature.BUNDLES, Feature.BULK_CHANGE, Feature.DOCUMENTS, Feature.PRICE_LISTS, Feature.CHANNELS)),
        ENTERPRISE(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, EnumSet.allOf(Feature.class)),
        UNTIERED(Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, EnumSet.allOf(Feature.class));

        private final int skus, lists, channels;
        private final Set<Feature> features;

        Tier(int skus, int lists, int channels, Set<Feature> features) {
            this.skus = skus; this.lists = lists; this.channels = channels; this.features = features;
        }
        public int skuCap() { return skus; }
        public int priceListCap() { return lists; }
        public int channelCap() { return channels; }
        public boolean unlimited() { return skus == Integer.MAX_VALUE; }
        public String label() { return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT); }
    }

    public enum Feature {
        VARIANTS("Variants"), BUNDLES("Packages"), BULK_CHANGE("Bulk change"), DOCUMENTS("Price list, label and product sheet PDFs"),
        PRICE_LISTS("More than one price list"), CHANNELS("Sales channels");
        private final String label;
        Feature(String label) { this.label = label; }
        public String label() { return label; }
    }

    /** The tier for a stored code; empty, blank or unknown means no tier, which is unlimited. */
    public static Tier tier(String code) {
        if (code == null || code.isBlank()) return Tier.UNTIERED;
        try { return Tier.valueOf(code.trim().toUpperCase(Locale.ROOT)); } catch (IllegalArgumentException e) { return Tier.UNTIERED; }
    }

    public static boolean allows(Tier tier, Feature feature) { return tier.features.contains(feature); }

    /** Why this feature isn't on the plan, or null when it is. */
    public static String featureProblem(Tier tier, Feature feature) {
        if (allows(tier, feature)) return null;
        return feature.label() + " is not included in the " + tier.label() + " plan. Upgrade the plan to use it.";
    }

    /** Why {@code adding} more items would pass the plan's limit, or null when they fit. */
    public static String skuProblem(Tier tier, long used, long adding) {
        if (adding <= 0 || tier.unlimited()) return null;
        if (used + adding <= tier.skuCap()) return null;
        return "The " + tier.label() + " plan allows " + tier.skuCap() + " items and variants and you have " + used
                + (adding == 1 ? ". Archive or delete some items, or upgrade the plan." : ", so " + adding + " more won't fit. Archive or delete some items, or upgrade the plan.");
    }

    /** Why another price list isn't allowed, or null when it is. {@code existing} counts the default list. */
    public static String priceListProblem(Tier tier, long existing) {
        if (existing < tier.priceListCap()) return null;
        return "The " + tier.label() + " plan allows " + tier.priceListCap() + " price list" + (tier.priceListCap() == 1 ? "" : "s")
                + ". Upgrade the plan to add more.";
    }

    /** Why another channel isn't allowed, or null when it is. */
    public static String channelProblem(Tier tier, long existing) {
        if (!allows(tier, Feature.CHANNELS)) return featureProblem(tier, Feature.CHANNELS);
        if (existing < tier.channelCap()) return null;
        return "The " + tier.label() + " plan allows " + tier.channelCap() + " channels. Upgrade the plan to add more.";
    }

    /** How enforcement is set: off (default), report (log only) or enforce. */
    public enum Mode {
        OFF, REPORT, ENFORCE;
        public static Mode of(String s) {
            if (s == null) return OFF;
            return switch (s.trim().toLowerCase(Locale.ROOT)) { case "enforce", "on", "true" -> ENFORCE; case "report" -> REPORT; default -> OFF; };
        }
    }
}
