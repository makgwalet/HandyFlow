package za.co.handyflow.platform.fleet.application.internal;

import java.util.Collection;
import java.util.Set;

/**
 * Hides most of a driver's ID or passport number from people who do not manage drivers, and makes sure a masked
 * value that comes back in an edit never overwrites the real number. Pure.
 */
public final class PersonalIdMask {

    private PersonalIdMask() {}

    /** Anyone holding one of these sees the full number. */
    static final Set<String> FULL_ACCESS = Set.of("FLEET_ADMIN", "FLEET_MANAGE", "FLEET_DRIVER_MANAGE");

    private static final char BULLET = '•';
    private static final int VISIBLE = 4;

    public static boolean canSeeFull(Collection<String> authorities) {
        return authorities != null && authorities.stream().anyMatch(FULL_ACCESS::contains);
    }

    /** "8501015800080" becomes "•••••••••0080". Short numbers are hidden entirely. Null and blank stay as they are. */
    public static String mask(String id) {
        if (id == null || id.isBlank()) return id;
        String t = id.trim();
        if (t.length() <= VISIBLE) return String.valueOf(BULLET).repeat(t.length());
        return String.valueOf(BULLET).repeat(t.length() - VISIBLE) + t.substring(t.length() - VISIBLE);
    }

    /** True when the text is a masked value (it carries a mask character), so it must never be saved as a number. */
    public static boolean isMasked(String s) {
        return s != null && (s.indexOf(BULLET) >= 0 || s.indexOf('*') >= 0);
    }

    /**
     * The ID number to store after an edit. A masked value means "unchanged" and keeps the stored number; anything
     * else, including blank, is what the person typed.
     */
    public static String forUpdate(String submitted, String stored) {
        return isMasked(submitted) ? stored : submitted;
    }
}
