package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.List;

/**
 * How the risk register informs an audit area's risk level (V1130, patch 0395). Pure logic, no database.
 * The register's view of an area is the highest rating among its OPEN risks, taking each risk's residual rating when it has one and its
 * inherent rating otherwise. It is advice only: the area's assessed risk (and any approved override) is never changed by it. When the register
 * rates the area higher than the current assessed level, or the area has open risks but has never been assessed, the area is flagged.
 */
public final class AreaRegisterRules {
    private AreaRegisterRules() {}

    public static final List<String> ORDER = List.of("LOW", "MEDIUM", "HIGH", "CRITICAL");

    public static int rank(String rating) { return rating == null ? -1 : ORDER.indexOf(rating); }

    /** The higher of two ratings; null counts as lowest. */
    public static String higher(String a, String b) { return rank(b) > rank(a) ? b : a; }

    /** The rating a single open risk contributes: residual if recorded, otherwise inherent. */
    public static String contribution(String inherentRating, String residualRating) { return residualRating != null ? residualRating : inherentRating; }

    /** True when the register rates the area above its current assessed level, or the area has register risks and no assessment. */
    public static boolean registerHigher(String registerRating, String currentAssessed) {
        if (registerRating == null) return false;
        return currentAssessed == null || rank(registerRating) > rank(currentAssessed);
    }
}
