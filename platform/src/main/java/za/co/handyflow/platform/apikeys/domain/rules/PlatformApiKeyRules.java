package za.co.handyflow.platform.apikeys.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The platform's API key rules (owner decision 0800, 23 Dec 2026). An API key is an integration credential, never a user password or a way to sign
 * in as a person. Pure, no Spring.
 *
 * A key looks like {@code hfk_l_<id>_<secret>} (l = live, t = test). The id is public and used to look the key up; the secret is 256 random bits,
 * shown once, and only its SHA-256 is stored (a one-way hash is enough because the secret is random, not chosen). A key holds an explicit list of
 * permission names; there is no wildcard and no default. A permission that is sensitive, financial or an administrator right makes the key high
 * risk: it needs an expiry and a second person to approve it before it can be used. A key can never hold the right to manage keys.
 */
public final class PlatformApiKeyRules {
    private PlatformApiKeyRules() {}

    public static final String PREFIX = "hfk_";
    public static final String LIVE = "LIVE", TEST = "TEST";
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL", ACTIVE = "ACTIVE", REVOKED = "REVOKED", EXPIRED = "EXPIRED";
    public static final int MAX_PERMISSIONS = 50;
    public static final int MIN_NAME = 3, MAX_NAME = 80;
    /** The key-management rights: no key may ever hold one, so a stolen key cannot mint more keys or approve itself. */
    public static final String MANAGE = "PLATFORM_API_KEYS_MANAGE", APPROVE = "PLATFORM_API_KEYS_APPROVE";
    public static final String KEY_RIGHTS_PREFIX = "PLATFORM_API_KEYS";

    private static final Pattern PERMISSION = Pattern.compile("^[A-Z][A-Z0-9_]{2,63}$");
    private static final Pattern INTEGRATION = Pattern.compile("^[a-z][a-z0-9-]{1,59}$");
    private static final Pattern KEY = Pattern.compile("^hfk_([lt])_([a-z0-9]{8})_([A-Za-z0-9_-]{43})$");
    /** Name parts that mark an administrator or money or people-admin right even when its stored sensitivity says NORMAL. */
    private static final List<String> HIGH_RISK_WORDS = List.of("_ADMIN", "PAYROLL", "PAYMENT", "LEDGER", "POSTING", "USER_", "ROLE_", "SETTINGS_", "SECURITY_MANAGE", "SUPERADMIN");

    public record Parsed(boolean live, String id, String secret) {}

    public static String format(boolean live, String id, String secret) { return PREFIX + (live ? "l" : "t") + "_" + id + "_" + secret; }

    /** Splits a presented key; null when it is not shaped like one. Never throws, never logs. */
    public static Parsed parse(String presented) {
        if (presented == null) return null;
        Matcher m = KEY.matcher(presented.trim());
        return m.matches() ? new Parsed("l".equals(m.group(1)), m.group(2), m.group(3)) : null;
    }

    public static String hash(String fullKey) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(fullKey.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** Constant-time comparison of two hashes. */
    public static boolean sameHash(String a, String b) {
        return a != null && b != null && MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public static String environment(String s) {
        String v = s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
        if (!LIVE.equals(v) && !TEST.equals(v)) throw new IllegalArgumentException("Environment must be LIVE or TEST.");
        return v;
    }

    public static boolean isHighRisk(String permission, String storedSensitivity) {
        if (storedSensitivity != null && !"NORMAL".equals(storedSensitivity)) return true;
        for (String w : HIGH_RISK_WORDS) if (permission.contains(w)) return true;
        return false;
    }

    public static String nameProblem(String name) {
        if (name == null || name.trim().length() < MIN_NAME || name.trim().length() > MAX_NAME) return "Give the key a name of " + MIN_NAME + " to " + MAX_NAME + " characters.";
        return null;
    }

    public static String integrationProblem(String integration) {
        return integration != null && INTEGRATION.matcher(integration.trim()).matches() ? null
                : "Name the integration in lower case letters, digits and hyphens (for example accounting-sync).";
    }

    /** Problems with a requested permission list, or null: explicit names only, no wildcard, none empty, no duplicates, never a key-management right. */
    public static String permissionsProblem(Collection<String> permissions) {
        if (permissions == null || permissions.isEmpty()) return "A key needs at least one permission. There is no default and no wildcard.";
        if (permissions.size() > MAX_PERMISSIONS) return "A key can hold at most " + MAX_PERMISSIONS + " permissions.";
        Set<String> seen = new java.util.HashSet<>();
        for (String p : permissions) {
            if (p == null || p.isBlank()) return "A permission name is empty.";
            if (p.contains("*") || p.contains("%") || p.contains("?")) return "Wildcard permissions are not allowed.";
            if (!PERMISSION.matcher(p).matches()) return "'" + p + "' is not a permission name (capital letters, digits and underscores).";
            if (p.startsWith(KEY_RIGHTS_PREFIX)) return "A key can never hold a key-management right.";
            if (!seen.add(p)) return "'" + p + "' is listed twice.";
        }
        return null;
    }

    /** An expiry must be in the future; a high-risk key must have one. */
    public static String expiryProblem(Instant expiresAt, boolean highRisk, Instant now) {
        if (expiresAt == null) return highRisk ? "A key with sensitive, financial or administrator permissions must expire; set an expiry date." : null;
        return expiresAt.isAfter(now) ? null : "The expiry must be in the future.";
    }

    /** A high-risk key starts waiting for a second person; any other key is active at once. */
    public static String initialStatus(boolean highRisk) { return highRisk ? PENDING_APPROVAL : ACTIVE; }

    /** The approver must be someone other than the person who created the key. */
    public static String approvalProblem(UUID creator, UUID approver) {
        if (approver == null) return "Your user could not be identified.";
        if (creator != null && creator.equals(approver)) return "A second person must approve a high-risk key; you created it.";
        return null;
    }

    /** What a key's state is now: stored status, with ACTIVE becoming EXPIRED once its expiry has passed. */
    public static String effectiveStatus(String stored, Instant expiresAt, Instant now) {
        if (ACTIVE.equals(stored) && expiresAt != null && !expiresAt.isAfter(now)) return EXPIRED;
        return stored;
    }

    public static boolean usable(String stored, Instant expiresAt, Instant now) { return ACTIVE.equals(effectiveStatus(stored, expiresAt, now)); }

    /** The permissions the person creating the key does not hold themselves: nobody can hand out more than they have. Null when all are held. */
    public static String notHeldProblem(Collection<String> requested, Collection<String> held) {
        for (String p : requested) if (held == null || !held.contains(p)) return "You cannot give a key '" + p + "' because you do not hold it yourself.";
        return null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason, so it can be explained later." : null;
    }
}
