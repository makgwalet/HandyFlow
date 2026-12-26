package za.co.handyflow.platform.admin.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.domain.model.*;
import za.co.handyflow.platform.admin.domain.repository.*;
import za.co.handyflow.platform.admin.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.Totp;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminUserRepository              adminUserRepo;
    private final AdminAuditLogRepository          auditRepo;
    private final AdminImpersonationSessionRepository impersonationRepo;
    private final PasswordEncoder                  passwordEncoder;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AdminTokenService                tokens;
    private final AdminLockoutService              lockout;

    /** Company token secret, for the read-only impersonation token only. Admin tokens: AdminTokenService. */
    @Value("${app.security.jwt.secret}")
    private String jwtSecret;

    // Impersonation token expiry — 15 minutes, read-only
    private static final long IMPERSONATION_TOKEN_EXPIRY_MS = 15 * 60 * 1000L;

    private static final ObjectMapper JSON = new ObjectMapper();

    // ── Step 1: password. The answer is always a five-minute PARTIAL token, never more ─────────────

    /** Not transactional: it changes nothing itself, and a wrong password is counted in a transaction of its own. */
    public AdminLoginResponse login(AdminLoginRequest req, String ipAddress) {
        AdminUser admin = adminUserRepo.findByEmail(req.email().toLowerCase()).filter(AdminUser::isActive)
                .orElseThrow(AdminAuthService::invalidCredentials);   // unknown and disabled answer the same
        refuseIfLocked(admin.getId());
        if (!passwordEncoder.matches(req.password(), admin.getPasswordHash())) {
            lockout.failed(admin.getId());
            throw invalidCredentials();
        }
        var partial = tokens.partial(admin.getId());
        return AdminLoginResponse.step(partial.token(), admin.isTotpEnabled() ? "TOTP_REQUIRED" : "TOTP_SETUP_REQUIRED", partial.expiresAt());
    }

    // ── Step 2: two-factor code ───────────────────────────────────────────────────────────────────

    @Transactional
    public AdminLoginResponse verifyTotp(AdminTotpRequest req, String ipAddress) {
        UUID adminId = tokens.read(req.partialToken())
                .filter(s -> s.state() == AdminTokenService.State.PARTIAL)
                .map(AdminTokenService.Session::adminId)
                .orElseThrow(AdminAuthService::invalidSession);
        AdminUser admin = activeAdmin(adminId);
        refuseIfLocked(adminId);
        // A secret that was shown but never confirmed is not two-factor.
        if (!admin.isTotpEnabled()) throw new HandyFlowException(
                "Set up two-factor authentication first", HttpStatus.CONFLICT, "TOTP_SETUP_REQUIRED");
        if (!Totp.matches(admin.getTotpSecret(), req.code(), Instant.now())) {
            lockout.failed(adminId);
            throw new HandyFlowException("Invalid or expired TOTP code", HttpStatus.UNAUTHORIZED, "INVALID_TOTP");
        }
        return afterTwoFactor(admin, ipAddress);
    }

    // ── Two-factor setup: only for the person in the PARTIAL token, only while it is off ───────────

    @Transactional
    public AdminTotpSetupResponse setupTotp(UUID adminUserId) {
        AdminUser admin = activeAdmin(adminUserId);
        refuseIfLocked(adminUserId);
        if (admin.isTotpEnabled()) throw totpAlreadyEnabled();
        String email = admin.getEmail();
        String secret = Totp.newSecret();
        if (adminUserRepo.storePendingTotpSecret(adminUserId, secret, Instant.now()) == 0) throw totpAlreadyEnabled();
        String otpAuthUri = "otpauth://totp/HandyFlow:%s?secret=%s&issuer=HandyFlow%%20Admin&algorithm=SHA1&digits=6&period=30"
                .formatted(email, secret);
        return new AdminTotpSetupResponse(secret, otpAuthUri);
    }

    /** The first right code switches two-factor on and counts as this sign-in's code. */
    @Transactional
    public AdminLoginResponse confirmTotpSetup(UUID adminUserId, String code, String ipAddress) {
        AdminUser admin = activeAdmin(adminUserId);
        refuseIfLocked(adminUserId);
        if (admin.isTotpEnabled()) throw totpAlreadyEnabled();
        if (!Totp.matches(admin.getTotpSecret(), code, Instant.now())) {
            lockout.failed(adminUserId);
            throw new HandyFlowException(
                    "TOTP code incorrect — scan the QR code again and retry",
                    HttpStatus.BAD_REQUEST, "INVALID_TOTP");
        }
        admin.enableTotp();
        adminUserRepo.save(admin);
        audit(admin, "ADMIN_TOTP_ENABLED", admin, null, ipAddress);
        return afterTwoFactor(admin, ipAddress);
    }

    // ── Step 3, only when required: a new password ────────────────────────────────────────────────

    @Transactional
    public AdminLoginResponse changeRequiredPassword(UUID adminUserId, String newPassword, String ipAddress) {
        AdminUser admin = activeAdmin(adminUserId);
        // Both hold when the token was made; checked again so a used token cannot change the password twice.
        if (!admin.isTotpEnabled() || !admin.isMustChangePassword()) throw invalidSession();
        String problem = AdminPasswordRules.problem(newPassword, admin.getEmail());
        if (problem == null && (passwordEncoder.matches(newPassword, admin.getPasswordHash())
                || passwordEncoder.matches(newPassword, AdminPasswordRules.SEEDED_HASH)))
            problem = "Choose a password that has not been used here before.";
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
        admin.changePassword(passwordEncoder.encode(newPassword));
        audit(admin, "ADMIN_PASSWORD_CHANGED", admin, null, ipAddress);
        return finish(admin, ipAddress);
    }

    // ── Two-factor reset: another platform owner, with a reason ───────────────────────────────────

    @Transactional
    public void resetTotp(UUID callerId, UUID targetId, String reason, String ipAddress) {
        AdminUser caller = activeAdmin(callerId);
        // The role is read from the record, not the token, so a role taken away counts at once.
        if (!"SUPERADMIN".equals(caller.getRole())) throw new HandyFlowException(
                "Only a platform owner can reset two-factor authentication", HttpStatus.FORBIDDEN, "PLATFORM_OWNER_REQUIRED");
        if (callerId.equals(targetId)) throw new HandyFlowException(
                "Another platform owner must reset your two-factor authentication", HttpStatus.CONFLICT, "SECOND_PERSON_REQUIRED");
        AdminUser target = adminUserRepo.findById(targetId).orElseThrow(() -> new HandyFlowException(
                "Admin not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
        target.resetTotp();
        adminUserRepo.save(target);
        audit(caller, "ADMIN_TOTP_RESET", target, json(Map.of("reason", reason.strip())), ipAddress);
        log.warn("Two-factor reset for admin {} by admin {}", targetId, callerId);
    }

    // ── Shared steps ──────────────────────────────────────────────────────────────────────────────

    private AdminLoginResponse afterTwoFactor(AdminUser admin, String ip) {
        lockout.clear(admin.getId());
        if (!admin.isMustChangePassword()) return finish(admin, ip);
        var step = tokens.passwordChange(admin.getId());
        return AdminLoginResponse.step(step.token(), "PASSWORD_CHANGE_REQUIRED", step.expiresAt());
    }

    private AdminLoginResponse finish(AdminUser admin, String ip) {
        admin.recordLogin(ip);
        adminUserRepo.save(admin);
        audit(admin, "ADMIN_LOGIN", admin, null, ip);
        var full = tokens.authenticated(admin);
        log.info("Admin login: {} from {}", admin.getEmail(), ip);
        return new AdminLoginResponse(full.token(), admin.getId(), admin.getEmail(), admin.getFullName(), admin.getRole(),
                "AUTHENTICATED", full.expiresAt(), AdminRole.authoritiesOf(admin.getRole()).stream().map(Enum::name).sorted().toList());
    }

    private AdminUser activeAdmin(UUID id) {
        return adminUserRepo.findById(id).filter(AdminUser::isActive).orElseThrow(AdminAuthService::invalidSession);
    }

    private void refuseIfLocked(UUID adminId) {
        if (lockout.isLocked(adminId)) throw new HandyFlowException(
                "Account temporarily locked due to too many failed attempts. Try again in 15 minutes.",
                HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_LOCKED");
    }

    private void audit(AdminUser by, String action, AdminUser target, String details, String ip) {
        auditRepo.save(AdminAuditLog.create(by.getId(), by.getEmail(), action, "ADMIN_USER",
                target.getId().toString(), target.getFullName(), details, ip));
    }

    static String json(Map<String, ?> details) {
        try {
            return JSON.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HandyFlowException invalidCredentials() {
        return new HandyFlowException("Invalid credentials", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
    }

    private static HandyFlowException invalidSession() {
        return new HandyFlowException("Invalid or expired session. Please log in again.", HttpStatus.UNAUTHORIZED, "INVALID_TOKEN");
    }

    private static HandyFlowException totpAlreadyEnabled() {
        return new HandyFlowException("Two-factor authentication is already on. Another platform owner must reset it first.",
                HttpStatus.CONFLICT, "TOTP_ALREADY_ENABLED");
    }

    // ── Impersonation ─────────────────────────────────────────────────────────

    @Transactional
    public String impersonateTenant(UUID adminUserId, String adminEmail,
                                     UUID tenantId, String tenantSlug,
                                     String reason, String ipAddress) {
        // Log the impersonation session
        AdminImpersonationSession session = AdminImpersonationSession.create(
                adminUserId, tenantId, adminEmail, tenantSlug, reason, ipAddress);
        impersonationRepo.save(session);

        auditRepo.save(AdminAuditLog.create(adminUserId, adminEmail,
                "IMPERSONATE_TENANT", "TENANT", tenantId.toString(),
                tenantSlug,
                json(Map.of("reason", reason == null ? "" : reason, "sessionId", session.getId().toString())),
                ipAddress));

        // Generate read-only impersonation JWT — includes tenantId but flagged as IMPERSONATION
        return generateImpersonationToken(tenantId, tenantSlug, adminEmail, session.getId());
    }

    // ── Token generation ──────────────────────────────────────────────────────

    /** Signed with the company secret, unlike admin tokens: it is used on company routes and JwtAuthFilter reads it. */
    private String generateImpersonationToken(UUID tenantId, String tenantSlug,
                                               String adminEmail, UUID sessionId) {
        Key key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject("IMPERSONATION")
                .claim("tenantId", tenantId.toString())
                .claim("tenantSlug", tenantSlug)
                .claim("adminEmail", adminEmail)
                .claim("sessionId", sessionId.toString())
                .claim("role", "IMPERSONATION")
                .claim("readOnly", true)
                // FIX: previously carried no "permissions" claim at all, which
                // (a) crashed JwtService.extractPermissions with an NPE, and
                // (b) even once that was fixed to return an empty set, meant
                // every @PreAuthorize("hasAuthority(...)") check denied the
                // request — a superadmin using "view as tenant" could
                // authenticate but see nothing. Grant exactly the
                // permissions explicitly marked read-only (see migration
                // V287) — this is the whole reason that flag exists.
                .claim("permissions", readOnlyPermissionNames())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + IMPERSONATION_TOKEN_EXPIRY_MS))
                .signWith(key)
                .compact();
    }

    /**
     * Raw JdbcTemplate, not a PermissionRepository import — this module's
     * package-info.java allowedDependencies is {@code {"shared"}} only,
     * same as every other cross-module data access in this class
     * (AdminService/AdminTenantDiagnosticService use the same pattern):
     * admin reaches into other modules' data via SQL against the shared
     * database, not by depending on their internal Java types.
     */
    private java.util.List<String> readOnlyPermissionNames() {
        return jdbc.queryForList("SELECT name FROM permissions WHERE is_read_only = true", String.class);
    }
}
