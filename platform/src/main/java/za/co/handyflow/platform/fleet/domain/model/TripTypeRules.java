package za.co.handyflow.platform.fleet.domain.model;

import za.co.handyflow.platform.shared.BusinessException;

import java.util.Locale;
import java.util.Set;

/**
 * What a trip is for. SARS wants business use proven trip by trip, so the driver must choose;
 * there is no quiet default to BUSINESS. Home-to-work travel (COMMUTE) is private use in law.
 */
public final class TripTypeRules {

    public static final Set<String> ALLOWED = Set.of("BUSINESS", "PRIVATE", "COMMUTE");

    private TripTypeRules() {}

    /** The upper-case type, or a BusinessException if none was chosen or it is unknown. */
    public static String require(String tripType) {
        if (tripType == null || tripType.isBlank()) {
            throw new BusinessException("Choose a trip type: Business, Private or Commute.");
        }
        String t = tripType.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED.contains(t)) {
            throw new BusinessException("Unknown trip type '" + tripType + "'. Use Business, Private or Commute.");
        }
        return t;
    }

    /** Only BUSINESS counts as business use. Anything else (including old odd values) is private. */
    public static boolean isBusiness(String tripType) {
        return "BUSINESS".equalsIgnoreCase(tripType);
    }
}
