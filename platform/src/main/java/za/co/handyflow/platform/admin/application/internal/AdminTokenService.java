package za.co.handyflow.platform.admin.application.internal;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.admin.domain.model.AdminAuthority;
import za.co.handyflow.platform.admin.domain.model.AdminRole;
import za.co.handyflow.platform.admin.domain.model.AdminUser;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Makes and reads admin portal tokens. They have their own secret (app.security.admin-jwt.secret), so a company, guard or portal token can
 * never pass here and an admin token can never pass there.
 * <p>
 * The state says how far the sign-in got. PARTIAL: only the password was right. PASSWORD_CHANGE: password and code were right, but a new
 * password must be chosen. AUTHENTICATED: finished. The first two last five minutes and are encrypted, not only signed, because a
 * signed token can be read by whoever holds it and the admin's id must not be shown before two-factor succeeds.
 */
@Service
public class AdminTokenService {

    public static final Duration FULL_LIFE = Duration.ofMinutes(30);
    static final Duration STEP_LIFE = Duration.ofMinutes(5);

    public enum State { PARTIAL, PASSWORD_CHANGE, AUTHENTICATED }

    public record Session(UUID adminId, State state, String role, String email, String fullName) {
        /** What this token allows: one sign-in step, or everything the role holds. */
        public Set<AdminAuthority> authorities() {
            return switch (state) {
                case PARTIAL -> Set.of(AdminAuthority.ADMIN_TWO_FACTOR_PENDING);
                case PASSWORD_CHANGE -> Set.of(AdminAuthority.ADMIN_PASSWORD_CHANGE_PENDING);
                case AUTHENTICATED -> AdminRole.authoritiesOf(role);
            };
        }
    }

    public record Issued(String token, Instant expiresAt) {}

    private final SecretKey signingKey;
    private final SecretKey stepKey;

    public AdminTokenService(@Value("${app.security.admin-jwt.secret}") String secret,
                             @Value("${app.security.jwt.secret}") String companySecret) {
        if (secret.equals(companySecret))
            throw new IllegalStateException("ADMIN_JWT_SECRET must not be the same value as JWT_SECRET");
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.stepKey = new SecretKeySpec(sha256("handyflow-admin-sign-in-step:" + secret), "AES");
    }

    Issued partial(UUID adminId) { return step(adminId, State.PARTIAL); }

    Issued passwordChange(UUID adminId) { return step(adminId, State.PASSWORD_CHANGE); }

    /** The only place a finished token is made. Callers must have checked the two-factor code. */
    Issued authenticated(AdminUser admin) {
        Instant now = Instant.now(), end = now.plus(FULL_LIFE);
        return new Issued(Jwts.builder()
                .subject(admin.getId().toString())
                .claim("state", State.AUTHENTICATED.name())
                .claim("role", admin.getRole())
                .claim("email", admin.getEmail())
                .claim("fullName", admin.getFullName())
                .issuedAt(Date.from(now)).expiration(Date.from(end))
                .signWith(signingKey).compact(), end);
    }

    private Issued step(UUID adminId, State state) {
        Instant now = Instant.now(), end = now.plus(STEP_LIFE);
        return new Issued(Jwts.builder()
                .subject(adminId.toString())
                .claim("state", state.name())
                .issuedAt(Date.from(now)).expiration(Date.from(end))
                .encryptWith(stepKey, Jwts.ENC.A256GCM).compact(), end);
    }

    /** Empty when the token is missing, altered, expired, or not an admin token. */
    public Optional<Session> read(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        try {
            boolean encrypted = token.chars().filter(c -> c == '.').count() == 4;
            Claims c = encrypted
                    ? Jwts.parser().decryptWith(stepKey).build().parseEncryptedClaims(token).getPayload()
                    : Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token).getPayload();
            State state = State.valueOf(c.get("state", String.class));
            // A finished sign-in is always the signed kind and an unfinished one always the encrypted kind.
            if (encrypted == (state == State.AUTHENTICATED)) return Optional.empty();
            return Optional.of(new Session(UUID.fromString(c.getSubject()), state,
                    c.get("role", String.class), c.get("email", String.class), c.get("fullName", String.class)));
        } catch (JwtException | IllegalArgumentException | NullPointerException e) {
            return Optional.empty();
        }
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
