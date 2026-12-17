package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;

/** The offline settings and device rules in one place, with no database or framework, so they can be tested alone (design: POS_OFFLINE_UPDATE_2026-12-17.md). */
final class PosOfflineRules {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,8}");
    private static final Pattern DEVICE_ID = Pattern.compile("[A-Za-z0-9_-]{8,40}");

    private PosOfflineRules() {}

    /** The short code on offline slip numbers: 2 to 8 letters or digits, upper-cased; null if not valid. Matches what the till app accepts. */
    static String normaliseCode(String raw) {
        if (raw == null) return null;
        String c = raw.trim().toUpperCase(Locale.ROOT);
        return CODE.matcher(c).matches() ? c : null;
    }

    /** The till app's own id (shown in its Settings), trimmed; null if it does not look like one. */
    static String normaliseDeviceId(String raw) {
        if (raw == null) return null;
        String c = raw.trim();
        return DEVICE_ID.matcher(c).matches() ? c : null;
    }

    static String normaliseName(String raw) {
        if (raw == null) return null;
        String n = raw.trim();
        return n.isEmpty() || n.length() > 100 ? null : n;
    }

    /** A revoke needs a reason of 1 to 200 characters. */
    static String normaliseReason(String raw) {
        if (raw == null) return null;
        String n = raw.trim();
        return n.isEmpty() || n.length() > 200 ? null : n;
    }

    /**
     * Null when the settings can be saved, otherwise why not. Switching offline selling on needs every owner limit; none has a default.
     * Optional checks (price tolerance, clock skew) are left unset until the owner chooses them, and the sync rules skip a check that is unset.
     */
    static String settingsProblem(boolean enabled, BigDecimal maxSale, BigDecimal maxTotal, Integer maxSales, Integer ageHours,
                                  BigDecimal tolerancePct, Integer skewMinutes) {
        if (maxSale != null && maxSale.signum() <= 0)   return "The most one offline sale may be worth must be above zero.";
        if (maxTotal != null && maxTotal.signum() <= 0) return "The most a till may hold unsent must be above zero.";
        if (maxSales != null && maxSales < 1)           return "The most unsent sales a till may hold must be at least 1.";
        if (ageHours != null && ageHours < 1)           return "How old the prices may be must be at least 1 hour.";
        if (skewMinutes != null && skewMinutes < 1)     return "The clock difference allowed must be at least 1 minute.";
        if (tolerancePct != null && (tolerancePct.signum() < 0 || tolerancePct.compareTo(BigDecimal.valueOf(100)) > 0)) {
            return "The price difference allowed must be between 0 and 100 percent.";
        }
        if (maxSale != null && maxTotal != null && maxSale.compareTo(maxTotal) > 0) {
            return "One sale cannot be allowed to be worth more than the whole amount a till may hold.";
        }
        if (enabled && (maxSale == null || maxTotal == null || maxSales == null || ageHours == null)) {
            return "Offline selling cannot be switched on until all four limits are set: the most one sale, the most held unsent, the most unsent sales, and how old the prices may be.";
        }
        return null;
    }

    /** True when offline selling is on and every required limit is set. */
    static boolean ready(boolean enabled, BigDecimal maxSale, BigDecimal maxTotal, Integer maxSales, Integer ageHours) {
        return enabled && maxSale != null && maxTotal != null && maxSales != null && ageHours != null;
    }
}
