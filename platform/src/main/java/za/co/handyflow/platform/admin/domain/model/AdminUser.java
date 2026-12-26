package za.co.handyflow.platform.admin.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "admin_users")
@org.hibernate.annotations.DynamicUpdate   // write only what changed, so two requests cannot undo each other's fields
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class AdminUser {

    @Id private UUID id = UUID.randomUUID();

    @Column(nullable = false, unique = true) private String  email;
    @Column(name = "password_hash", nullable = false) private String  passwordHash;
    @Column(name = "full_name",     nullable = false) private String  fullName;
    @Column(nullable = false)                          private String  role = "SUPERADMIN";

    // TOTP
    @Column(name = "totp_secret")      private String  totpSecret;
    @Column(name = "totp_enabled")     private boolean totpEnabled = false;
    @Column(name = "totp_verified_at") private Instant totpVerifiedAt;

    // Session
    @Column(name = "last_login_at")  private Instant lastLoginAt;
    @Column(name = "last_login_ip")  private String  lastLoginIp;
    // Written only by AdminLockoutService, in its own transaction.
    @Column(name = "failed_attempts", updatable = false) private int    failedAttempts = 0;
    @Column(name = "locked_until",    updatable = false) private Instant lockedUntil;
    @Column(name = "must_change_password", nullable = false) private boolean mustChangePassword = false;
    @Column(name = "password_changed_at") private Instant passwordChangedAt;
    @Column(nullable = false)        private boolean active = true;
    @Column(name = "created_at")    private Instant createdAt;
    @Column(name = "updated_at")    private Instant updatedAt;

    public static AdminUser create(String email, String passwordHash,
                                    String fullName, String role) {
        AdminUser u      = new AdminUser();
        u.email          = email.toLowerCase().trim();
        u.passwordHash   = passwordHash;
        u.fullName       = fullName;
        u.role           = role != null ? role : "SUPERADMIN";
        u.totpEnabled    = false;
        u.failedAttempts = 0;
        u.active         = true;
        u.createdAt      = Instant.now();
        u.updatedAt      = Instant.now();
        return u;
    }

    public void recordLogin(String ip) {
        this.lastLoginAt    = Instant.now();
        this.lastLoginIp    = ip;
        this.updatedAt      = Instant.now();
    }

    /** A new, unconfirmed secret. The sign-in itself uses AdminUserRepository.storePendingTotpSecret, which is safe against a late request. */
    public void setupTotp(String secret) {
        this.totpSecret  = secret;
        this.totpEnabled = false; // not enabled until first successful verification
        this.updatedAt   = Instant.now();
    }

    public void enableTotp() {
        this.totpEnabled    = true;
        this.totpVerifiedAt = Instant.now();
        this.updatedAt      = Instant.now();
    }

    public void deactivate() { this.active = false; this.updatedAt = Instant.now(); }

    /** Two-factor starts again from nothing at the next sign-in. */
    public void resetTotp() {
        this.totpSecret     = null;
        this.totpEnabled    = false;
        this.totpVerifiedAt = null;
        this.updatedAt      = Instant.now();
    }

    public void requirePasswordChange() { this.mustChangePassword = true; this.updatedAt = Instant.now(); }

    public void changePassword(String newHash) {
        this.passwordHash       = newHash;
        this.mustChangePassword = false;
        this.passwordChangedAt  = Instant.now();
        this.updatedAt          = Instant.now();
    }
}
