package za.co.handyflow.platform.apikeys.domain.rules;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * What decides whether a request carrying an API key is let in (owner decision 0800, patch 1007). Pure, no Spring. The order of the checks is
 * the order of the {@link Outcome} list: a key that is unknown, wrong, not usable or for the other environment is refused with the same plain
 * "invalid or expired" answer so a caller cannot tell which; after that come the hard limits (areas a key may never reach), then whether the
 * key's integration is registered for that method and path, then the company's standing.
 *
 * Nothing here lets a key act as a person: the filter built on these rules sets no user.
 */
public final class PlatformApiKeyRequestRules {
    private PlatformApiKeyRequestRules() {}

    public static final String BEARER_PREFIX = "Bearer " + PlatformApiKeyRules.PREFIX;

    public enum Outcome {
        OK(200, null),
        MALFORMED(401, "Invalid or expired API key."),
        UNKNOWN_KEY(401, "Invalid or expired API key."),
        WRONG_SECRET(401, "Invalid or expired API key."),
        NOT_ACTIVE(401, "Invalid or expired API key."),
        WRONG_ENVIRONMENT(401, "Invalid or expired API key."),
        HARD_LIMIT(403, "An API key can never reach this part of the platform."),
        NOT_REGISTERED(403, "This API key's integration is not registered for that endpoint."),
        COMPANY_READ_ONLY(403, "This company's HandyFlow account is not active. API keys are read-only until it is restored."),
        COMPANY_BLOCKED(403, "This company's HandyFlow account is not active. API keys are disabled until it is restored.");

        private final int status; private final String message;
        Outcome(int status, String message) { this.status = status; this.message = message; }
        public int status() { return status; }
        public String message() { return message; }
    }

    /** What a company's standing allows a key to do. */
    public enum Standing { FULL, READ_ONLY, BLOCKED }

    /** What is stored for a key, without anything secret except the hash. */
    public record KeyRow(UUID id, UUID tenantId, String integration, String environment, String secretHash, String status, Instant expiresAt, List<String> permissions) {}

    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");
    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");
    /** Path segments (and anything that starts with them) a key can never reach, however its permissions read: people, sign-in, roles, settings, keys, money movement. */
    private static final List<String> NEVER = List.of("auth", "admin", "identity", "user", "role", "platform", "setting", "password", "token", "session", "api-key",
            "apikey", "payroll", "payment", "posting", "ledger", "journal", "bank", "portal", "guard", "impersonat");
    private static final Pattern ROUTE = Pattern.compile("^(GET|POST|PUT|PATCH|DELETE) (/api/v1/[A-Za-z0-9/*._{}-]*)$");

    /** The key in an Authorization header, or null when the header does not carry one. Never throws, never logs. */
    public static String presented(String authorization) {
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) return null;
        return authorization.substring("Bearer ".length()).trim();
    }

    /** The reason a path is out of reach for every key, or null. Odd paths (encoded, dot segments, doubled slashes, matrix parameters) are refused outright. */
    public static String hardLimit(String path) {
        if (path == null || !path.startsWith("/api/v1/")) return "outside the API";
        if (path.contains("%") || path.contains(";") || path.contains("..") || path.contains("//") || path.contains("\\") || path.contains("/./")) return "unusual path";
        for (String seg : path.substring(1).toLowerCase(Locale.ROOT).split("/")) {
            for (String n : NEVER) if (seg.startsWith(n)) return n;
        }
        return null;
    }

    /** Whether a registered route entry ("GET /api/v1/orders/**") is well formed and does not reach a hard-limited area. */
    public static String routeProblem(String entry) {
        if (entry == null) return "empty";
        java.util.regex.Matcher m = ROUTE.matcher(entry.trim());
        if (!m.matches()) return "not 'METHOD /api/v1/path'";
        String p = m.group(2);
        String[] segs = p.substring(1).split("/", -1);
        for (int i = 0; i < segs.length; i++) {
            if (segs[i].isEmpty()) return "empty path part";
            if (segs[i].contains("**") && !(segs[i].equals("**") && i == segs.length - 1)) return "'**' may only be the last part";
            if (segs[i].contains("*") && !segs[i].equals("*") && !segs[i].equals("**")) return "'*' must be a whole path part";
        }
        if (p.equals("/api/v1/**") || p.equals("/api/v1/*")) return "too wide";
        String limit = hardLimit(p.replace("*", "x"));
        return limit != null ? "reaches a part no key may reach (" + limit + ")" : null;
    }

    /** Whether a request matches any registered route. Malformed entries never match. */
    public static boolean registered(String method, String path, List<String> routes) {
        if (routes == null || method == null || path == null) return false;
        String m = method.toUpperCase(Locale.ROOT);
        for (String r : routes) {
            if (routeProblem(r) != null) continue;
            int sp = r.trim().indexOf(' ');
            if (!r.trim().substring(0, sp).equals(m)) continue;
            if (matches(r.trim().substring(sp + 1), path)) return true;
        }
        return false;
    }

    private static boolean matches(String pattern, String path) {
        String[] pp = pattern.substring(1).split("/", -1), xx = path.substring(1).split("/", -1);
        for (int i = 0; i < pp.length; i++) {
            if (pp[i].equals("**")) return xx.length >= i;
            if (i >= xx.length) return false;
            if (!pp[i].equals("*") && !pp[i].equals(xx[i])) return false;
        }
        return pp.length == xx.length;
    }

    /** The registered routes that are well formed, for the start-up log. */
    public static List<String> usableRoutes(List<String> routes) {
        List<String> ok = new ArrayList<>();
        if (routes != null) for (String r : routes) if (routeProblem(r) == null) ok.add(r.trim());
        return ok;
    }

    /** The key's permissions as authorities, never a key-management right (a key cannot hold one, and this keeps it so even if a row were edited by hand). */
    public static List<String> authorities(List<String> permissions) {
        List<String> out = new ArrayList<>();
        if (permissions != null) for (String p : permissions) if (p != null && !p.startsWith(PlatformApiKeyRules.KEY_RIGHTS_PREFIX)) out.add(p);
        return out;
    }

    /**
     * The decision for one request. {@code row} is null when no key has that id. The presented key is always hashed, found or not, so the work done
     * does not tell a caller whether the id exists.
     */
    public static Outcome check(String presentedKey, KeyRow row, String serverEnvironment, String method, String path, List<String> routes, Standing standing, Instant now) {
        PlatformApiKeyRules.Parsed parsed = PlatformApiKeyRules.parse(presentedKey);
        if (parsed == null) return Outcome.MALFORMED;
        String hash = PlatformApiKeyRules.hash(presentedKey.trim());
        if (row == null) { PlatformApiKeyRules.sameHash(hash, hash); return Outcome.UNKNOWN_KEY; }
        if (!PlatformApiKeyRules.sameHash(hash, row.secretHash())) return Outcome.WRONG_SECRET;
        if (!PlatformApiKeyRules.usable(row.status(), row.expiresAt(), now)) return Outcome.NOT_ACTIVE;
        if (!row.environment().equals(serverEnvironment) || parsed.live() != PlatformApiKeyRules.LIVE.equals(row.environment())) return Outcome.WRONG_ENVIRONMENT;
        if (hardLimit(path) != null) return Outcome.HARD_LIMIT;
        if (!registered(method, path, routes)) return Outcome.NOT_REGISTERED;
        if (standing == Standing.BLOCKED) return Outcome.COMPANY_BLOCKED;
        if (standing == Standing.READ_ONLY && !SAFE.contains(method.toUpperCase(Locale.ROOT))) return Outcome.COMPANY_READ_ONLY;
        return Outcome.OK;
    }

    public static boolean isWrite(String method) { return method != null && WRITE_METHODS.contains(method.toUpperCase(Locale.ROOT)); }

    /** The path as it is kept in the access history: no query string, no more than 300 characters. */
    public static String loggedPath(String path) {
        if (path == null) return "";
        String p = path.length() > 300 ? path.substring(0, 300) : path;
        return p.replaceAll("[\\r\\n\\t]", "?");
    }
}
