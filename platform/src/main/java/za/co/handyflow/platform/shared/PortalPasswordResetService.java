package za.co.handyflow.platform.shared;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Forgot and reset password for the shared portal login, for any module's client portal. The module decides who may ask
 * and how the link is sent; this only makes and checks the one-time token. Only a hash of the token is stored.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortalPasswordResetService {

    public static final long RESET_MINUTES = 15;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final PortalUserRepository users;
    private final PasswordEncoder encoder;

    /** Makes a new link token for this person. Any earlier unused token stops working. */
    @Transactional
    public String issue(UUID portalUserId) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        jdbc.update("UPDATE portal_password_resets SET used_at = now() WHERE portal_user_id = ? AND used_at IS NULL", portalUserId);
        jdbc.update("INSERT INTO portal_password_resets (portal_user_id, token_hash, expires_at) VALUES (?, ?, ?)",
                portalUserId, sha256(token), java.sql.Timestamp.from(Instant.now().plusSeconds(RESET_MINUTES * 60)));
        return token;
    }

    /** Sets the new password if the token is real, unused and in date. Every failure gives the same answer. */
    @Transactional
    public void reset(String token, String newPassword) {
        if (token == null || token.isBlank()) throw bad();
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT portal_user_id, expires_at, used_at FROM portal_password_resets WHERE token_hash = ?", sha256(token.trim()));
        if (rows.isEmpty()) throw bad();
        Map<String, Object> row = rows.get(0);
        if (row.get("used_at") != null || ((java.sql.Timestamp) row.get("expires_at")).toInstant().isBefore(Instant.now())) throw bad();
        PortalUser user = users.findById((UUID) row.get("portal_user_id")).orElseThrow(PortalPasswordResetService::bad);
        if (!user.isActive()) throw bad();
        user.changePasswordHash(encoder.encode(newPassword));
        users.save(user);
        jdbc.update("UPDATE portal_password_resets SET used_at = now() WHERE portal_user_id = ? AND used_at IS NULL", user.getId());
        log.info("Portal password reset for {}", user.getEmail());
    }

    private static HandyFlowException bad() {
        return new HandyFlowException("This reset link is invalid or has expired. Please ask for a new one.", HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN");
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
