package za.co.handyflow.platform.shared;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

@Slf4j
@Service
public class JwtService {
    private final SecretKey signingKey;
    private final long expirationMs;
    /** Optional: absent in plain unit tests, in which case no tcv claim is written. */
    private TokenVersions tokenVersions;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTokenVersions(TokenVersions tokenVersions) {
        this.tokenVersions = tokenVersions;
    }

    public JwtService(
            @Value("${app.security.jwt.secret}") String secret,
            @Value("${app.security.jwt.expiration-ms}") long expirationMs
    ) {
        // WHY Keys.hmacShaKeyFor instead of just using the string?
        // JJWT requires a properly sized key for HS256 (256 bits minimum).
        // This method ensures the key meets that requirement.
        this.signingKey = Keys.hmacShaKeyFor(
                secret.getBytes(StandardCharsets.UTF_8)
        );
        this.expirationMs = expirationMs;
    }

    // NEW: backs the fix to AuthResponse.expiresIn, which was hardcoded to
    // 86400L in two separate places (AuthService.buildAuthResponse() and
    // UserManagementService.acceptInvitation()) — completely independent
    // of this class's own configured app.security.jwt.expiration-ms.
    // Whatever the real token's expiry actually is, this is the one place
    // that value should be read from, so the two can never silently drift
    // apart again.
    public long getExpirationSeconds() {
        return expirationMs / 1000;
    }

    public String generateToken(UUID userId, UUID tenantId,
                                String email, String firstName,
                                String lastName, Set<String> permissions) {
        return generateToken(userId, tenantId, email, firstName, lastName, permissions, 0, System.currentTimeMillis() * 1000);
    }

    /**
     * @param accessVersion the version of the membership's access that {@code permissions} belong to ("acv"), see {@link MembershipVersions}
     * @param rightsAt      when they were read, in microseconds ("rat")
     */
    public String generateToken(UUID userId, UUID tenantId, String email, String firstName, String lastName, Set<String> permissions, int accessVersion, long rightsAt) {
        int tcv = tokenVersions != null ? tokenVersions.current(tenantId) : 0;
        return Jwts.builder()
                .subject(userId.toString())
                .audience().add(WorkerApps.WEB).and()
                .claims(Map.of(
                        "acv", accessVersion,
                        "rat", rightsAt,
                        "tcv", tcv,
                        "tenantId", tenantId.toString(),
                        "email", email,
                        "firstName", firstName != null ? firstName : "",
                        "lastName",  lastName  != null ? lastName  : "",
                        // Packed: the plain list outgrew the 8 KB header limit once Clinic had its own permission catalogue.
                        "pz", PermissionCodec.encode(permissions)
                ))
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expirationMs))
                .signWith(signingKey)
                .compact();

    }

    /** How long a token of an app counts; the phone renews it with the key of the device. */
    public static final java.time.Duration WORKER_TOKEN = java.time.Duration.ofMinutes(15);

    /** For an app of field workers: aud is the app, and the permissions are at most those of the app. See {@code WorkerApps}. */
    public String generateWorkerToken(UUID userId, UUID tenantId, String firstName, String lastName, Set<String> permissions, int accessVersion, long rightsAt,
                                      WorkerToken worker) {
        Map<String, Object> claims = new java.util.HashMap<>();
        claims.put("acv", accessVersion);
        claims.put("rat", rightsAt);
        claims.put("tcv", tokenVersions != null ? tokenVersions.current(tenantId) : 0);
        claims.put("tenantId", tenantId.toString());
        claims.put("firstName", firstName != null ? firstName : "");
        claims.put("lastName", lastName != null ? lastName : "");
        claims.put("role", TokenKinds.WORKER);
        claims.put("did", worker.deviceId().toString());
        claims.put("wsn", worker.sessionId().toString());
        claims.put("snd", worker.sendOnly());
        claims.put("pz", PermissionCodec.encode(permissions));
        return Jwts.builder().subject(userId.toString()).audience().add(WorkerApps.AUDIENCE + worker.app()).and().claims(claims)
                .issuedAt(new Date()).expiration(new Date(System.currentTimeMillis() + WORKER_TOKEN.toMillis())).signWith(signingKey).compact();
    }

    /** aud, or null for a token from before it was written. More than one is none that we make, so it opens nothing. */
    public String extractAudience(String token) {
        Set<String> aud = extractClaim(token, Claims::getAudience);
        return aud == null || aud.isEmpty() ? null : aud.size() == 1 ? aud.iterator().next() : "?";
    }

    /** Only for a token of an app. */
    public WorkerToken extractWorker(String token) {
        return extractClaim(token, c -> new WorkerToken(c.getAudience().iterator().next().substring(WorkerApps.AUDIENCE.length()),
                UUID.fromString(c.get("did", String.class)), UUID.fromString(c.get("wsn", String.class)), Boolean.TRUE.equals(c.get("snd", Boolean.class))));
    }

    public String extractUserId(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public String extractTenantId(String token) {
        return  extractClaim(token, claims -> claims.get("tenantId", String.class));
    }

    public String extractEmail(String token) {
        return extractClaim(token, claims -> claims.get("email", String.class));
    }

    /** Returns "FirstName LastName" from the JWT, or empty string if absent. */
    public String extractName(String token) {
        String fn = extractClaim(token, claims -> claims.get("firstName", String.class));
        String ln = extractClaim(token, claims -> claims.get("lastName",  String.class));
        fn = fn != null ? fn : "";
        ln = ln != null ? ln : "";
        String full = (fn + " " + ln).trim();
        return full.isEmpty() ? "" : full;
    }

    /**
     * True for an admin-impersonation token (AdminAuthService.
     * generateImpersonationToken — subject "IMPERSONATION", claim
     * "role": "IMPERSONATION"). JwtAuthFilter uses this to tell
     * TenantContext the current request has no real tenant user behind
     * it, so TenantContext.getCurrentUserId() can fail with a clear,
     * intentional message instead of a raw UUID-parse exception — the
     * subject of this token is literally the string "IMPERSONATION",
     * not a user UUID, precisely because no real user is impersonating
     * anyone; it's read-only support access.
     */
    public boolean isImpersonation(String token) {
        String role = extractClaim(token, claims -> claims.get("role", String.class));
        return "IMPERSONATION".equals(role);
    }

    /**
     * FIX (Admin Console gap analysis): this threw a NullPointerException
     * for any token with no "permissions" claim at all — which is exactly
     * the shape of the admin-impersonation JWT AdminAuthService.
     * generateImpersonationToken() issues (it carries "role":"IMPERSONATION"
     * and "readOnly":true, but never a "permissions" claim). Because
     * JwtAuthFilter catches this broadly and just logs + falls through
     * unauthenticated, the failure was silent: the entire "view tenant
     * read-only" impersonation feature — despite a fully-built session
     * table, audit log, and TOTP-gated superadmin login behind it —
     * could never actually reach a business endpoint. This fix only makes
     * the extraction null-safe (empty set instead of throwing); it does
     * NOT yet make impersonation functionally useful, since every business
     * endpoint requires a specific granted authority (e.g.
     * "INVOICE_READ") and an empty set satisfies none of them — that
     * still needs a real design decision (a dedicated read-only authority
     * set, or a distinct authorization path for role=IMPERSONATION) rather
     * than being guessed at here. See PLATFORM-ENGINES-PROGRESS.md.
     */
    @SuppressWarnings("unchecked")
    public Set<String> extractPermissions(String token) {
        return extractClaim(token, claims -> {
            Object packed = claims.get("pz");
            if (packed instanceof String s) {
                return PermissionCodec.decode(s);
            }
            // Tokens issued before the packed claim, and the admin read-only token, carry the plain list.
            Object raw = claims.get("permissions");
            if (raw == null) {
                return Set.of();
            }
            return Set.copyOf((java.util.List<String>) raw);
        });
    }

    /** The tenant token version the token was minted with; 0 for tokens that predate the claim. */
    public int extractTokenVersion(String token) {
        Integer v = extractClaim(token, claims -> claims.get("tcv", Integer.class));
        return v == null ? 0 : v;
    }

    /** The access version of the membership; 0 for tokens from before the claim. */
    public int extractAccessVersion(String token) {
        Integer v = extractClaim(token, claims -> claims.get("acv", Integer.class));
        return v == null ? 0 : v;
    }

    /** When the rights in the token were read, in microseconds; for tokens from before the claim, when it was made. */
    public long extractRightsAt(String token) {
        return extractClaim(token, claims -> claims.get("rat") instanceof Number n ? n.longValue() : claims.getIssuedAt() == null ? Long.MAX_VALUE : claims.getIssuedAt().getTime() * 1000);
    }

    /** The token's role claim, or null for an ordinary user token. */
    public String extractRole(String token) {
        return extractClaim(token, claims -> claims.get("role", String.class));
    }

    /** False for a guard session token: it may only be used on guard routes (see {@link TokenKinds}). */
    public boolean mayActAsTenantUser(String token) {
        return TokenKinds.mayActAsTenantUser(extractRole(token));
    }

    public boolean isTokenValid(String token) {
        try {
            parseClaims(token);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.warn("Invalid JWT token: {}", e.getMessage());
            return false;
        }
    }

    private <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        return claimsResolver.apply(parseClaims(token));
    }

    public Claims extractAllClaims(String token) { return parseClaims(token); }
    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}