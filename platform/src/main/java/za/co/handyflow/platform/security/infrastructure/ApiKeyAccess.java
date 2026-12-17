package za.co.handyflow.platform.security.infrastructure;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What a public API key may do. Pure rules, no Spring, so they can be tested on their own.
 *
 * Security audit 1.5: keys used to be given USER_READ (and USER_UPDATE for write keys), which no security endpoint accepts, so a key could not read security data,
 * while those authorities opened the identity, tenant and HR employee endpoints. A key with no scope was valid on every path.
 *
 * Now:
 *  - a key gets SECURITY_READ, and SECURITY_MANAGE only when it is not read-only. Since V1361 the eight actions that used to need only
 *    SECURITY_MANAGE have their own permissions, so a write key carries those too: what an existing integration could do does not change.
 *    A key never gets SECURITY_BILLING_MANAGE (billing asked for SECURITY_ADMIN, which a key never had) or SECURITY_ARMOURY_ADMIN (its
 *    report-lost and decommission routes asked for SECURITY_ADMIN, so granting it would widen keys). Registering a firearm or recording a
 *    service over an API key therefore no longer works; no key is known to do that, and giving it back is one line here;
 *  - a key can only ever reach /api/v1/security/**, whatever its scope says; no scope means all of that, not all of the platform;
 *  - a key can never reach key and webhook management, payroll, or the guard credential actions (enrol, device replacement, token revocation): a stolen key
 *    must not be able to mint more keys, point webhooks at internal addresses, change pay or take over a guard's login.
 */
public final class ApiKeyAccess {

    public static final String SECURITY_ROOT = "/api/v1/security/";

    /** Shown to the person creating a key and returned to a key that cannot be used. */
    public static final String BRANCH_UNSUPPORTED = "Branch-limited API keys are not supported yet (the security endpoints do not filter by branch). Create the key without a branch.";

    /**
     * Invoicing, read only (chunk 94). A key reaches these only when its scope names one of them on purpose: a key with no scope still means "all security
     * endpoints" and nothing else. Settings, branches, custom fields, key and webhook management and every write stay out of reach.
     */
    public static final String INVOICING_ROOT = "/api/v1/invoicing/";
    private static final List<String> INVOICING_READABLE = List.of(
            INVOICING_ROOT + "invoices", INVOICING_ROOT + "quotes", INVOICING_ROOT + "receipts", INVOICING_ROOT + "credit-notes", INVOICING_ROOT + "export");

    private static final Pattern GUARD_CREDENTIALS = Pattern.compile("^/api/v1/security/guards/[^/]+/(enrol|initiate-device-replacement|revoke-tokens|reveal|face)(/.*)?$");
    private static final List<String> BLOCKED_PREFIXES = List.of(SECURITY_ROOT + "public-api", SECURITY_ROOT + "payroll");

    private ApiKeyAccess() {}

    /** What SECURITY_MANAGE alone used to allow and now has its own name (V1361). A write key keeps all of it. */
    static final Set<String> MANAGE_SPLIT = Set.of(
            "SECURITY_ATTENDANCE_OVERRIDE", "SECURITY_ROSTER_MANAGE", "SECURITY_INCIDENT_MANAGE", "SECURITY_INCIDENT_CLOSE",
            "SECURITY_CONTROL_ROOM", "SECURITY_PATROL_MANAGE", "SECURITY_SITE_MANAGE", "SECURITY_CLIENT_PORTAL_MANAGE");

    public static Set<String> authorities(boolean readOnly) {
        if (readOnly) return Set.of("SECURITY_READ");
        Set<String> all = new java.util.HashSet<>(MANAGE_SPLIT);
        all.add("SECURITY_READ");
        all.add("SECURITY_MANAGE");
        return Set.copyOf(all);
    }

    /** True for a path under one of the invoicing areas an API key may read. */
    public static boolean invoicingReadable(String uri) {
        if (uri == null || uri.contains("..") || uri.contains("//")) return false;
        for (String r : INVOICING_READABLE) if (uri.equals(r) || uri.startsWith(r + "/")) return true;
        return false;
    }

    /** What a key holds on this path: INVOICE_READ on invoicing, the security authorities elsewhere. */
    public static Set<String> authoritiesFor(String uri, boolean readOnly) {
        return invoicingReadable(uri) ? Set.of("INVOICE_READ") : authorities(readOnly);
    }

    /** Invoicing is read only for every key, however it was created. */
    public static boolean methodAllowed(String uri, String method) {
        if (!invoicingReadable(uri)) return true;
        return "GET".equals(method) || "HEAD".equals(method);
    }

    /** Paths no API key may call, whatever its scope. */
    public static boolean blocked(String uri) {
        if (uri == null) return true;
        for (String p : BLOCKED_PREFIXES) if (uri.startsWith(p)) return true;
        return GUARD_CREDENTIALS.matcher(uri).matches();
    }

    /** prefixes null or empty means "all security endpoints". Anything outside /api/v1/security/ or on the blocked list is out, even if a prefix names it. */
    public static boolean inScope(String uri, List<String> prefixes) {
        if (invoicingReadable(uri)) {
            if (prefixes == null) return false;
            for (String p : prefixes) if (p != null && p.startsWith(INVOICING_ROOT) && !p.contains("..") && uri.startsWith(p)) return true;
            return false;
        }
        if (uri == null || !uri.startsWith(SECURITY_ROOT) || blocked(uri)) return false;
        if (prefixes == null || prefixes.isEmpty()) return true;
        for (String p : prefixes) if (p != null && !p.isBlank() && uri.startsWith(p)) return true;
        return false;
    }

    /** First problem with a scope someone wants to save, or null. Used when a key is created. */
    public static String scopeProblem(List<String> prefixes) {
        if (prefixes == null) return null;
        for (String p : prefixes) {
            if (p != null && p.startsWith(INVOICING_ROOT)) {
                if (!invoicingReadable(p)) return "Invoicing scope prefixes must be under invoices, quotes, receipts, credit-notes or export, for example " + INVOICING_ROOT + "invoices";
                continue;
            }
            if (p == null || !p.startsWith(SECURITY_ROOT)) return "Every scope prefix must start with " + SECURITY_ROOT + " (or " + INVOICING_ROOT + "invoices and the other read-only invoicing areas)";
        }
        return null;
    }
}
