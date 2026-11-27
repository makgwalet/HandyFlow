package za.co.handyflow.platform.payrollbureau.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.payrollbureau.domain.rules.SelfServiceRules;

import java.time.Instant;
import java.util.UUID;

/** One employee's right to sign in and see their own payslips, leave and certificates. Only the hash of the invite token is kept. */
@Entity
@Table(name = "pay_employee_access")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PayEmployeeAccess {
    @Id private UUID id = UUID.randomUUID();
    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "pay_client_id", nullable = false) private UUID payClientId;
    @Column(name = "pay_employee_id", nullable = false) private UUID payEmployeeId;
    @Column(name = "portal_user_id") private UUID portalUserId;
    @Column(name = "invite_email", nullable = false) private String inviteEmail;
    @Column(name = "status", nullable = false) private String status = SelfServiceRules.INVITED;
    @Column(name = "token_hash") private String tokenHash;
    @Column(name = "token_expires_at") private Instant tokenExpiresAt;
    @Column(name = "failed_attempts", nullable = false) private int failedAttempts;
    @Column(name = "invited_by") private UUID invitedBy;
    @Column(name = "invited_at", nullable = false, updatable = false) private Instant invitedAt = Instant.now();
    @Column(name = "accepted_at") private Instant acceptedAt;
    @Column(name = "revoked_by") private UUID revokedBy;
    @Column(name = "revoked_at") private Instant revokedAt;
    @Version private Long version;

    public static PayEmployeeAccess invite(PayEmployee e, String email, String tokenHash, UUID by) {
        PayEmployeeAccess a = new PayEmployeeAccess();
        a.tenantId = e.getTenantId(); a.payClientId = e.getPayClientId(); a.payEmployeeId = e.getId();
        a.inviteEmail = email.trim().toLowerCase(); a.tokenHash = tokenHash; a.invitedBy = by;
        a.tokenExpiresAt = Instant.now().plusSeconds(SelfServiceRules.INVITE_DAYS * 24 * 3600);
        return a;
    }

    public void activate(UUID portalUserId) {
        this.portalUserId = portalUserId; status = SelfServiceRules.ACTIVE; acceptedAt = Instant.now();
        tokenHash = null; tokenExpiresAt = null; failedAttempts = 0;
    }

    /** A wrong ID check. Returns true when this one locked the invite. */
    public boolean recordFailure() {
        failedAttempts++;
        if (SelfServiceRules.locksAfter(failedAttempts)) { status = SelfServiceRules.LOCKED; tokenHash = null; tokenExpiresAt = null; return true; }
        return false;
    }

    public void revoke(UUID by) {
        status = SelfServiceRules.REVOKED; revokedBy = by; revokedAt = Instant.now(); tokenHash = null; tokenExpiresAt = null;
    }

    public boolean live() { return SelfServiceRules.INVITED.equals(status) || SelfServiceRules.ACTIVE.equals(status); }
}
