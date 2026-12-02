package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/** A candidate's invite to, and access of, the candidate portal. Only this module's code reads the table. */
@Entity(name = "RecruitmentAgencyCandidatePortalGrant")
@Table(name = "reca_candidate_portal_grants")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecCandidatePortalGrant {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false) private UUID tenantId;
    @Column(name = "candidate_id", nullable = false) private UUID candidateId;
    @Column(name = "portal_user_id") private UUID portalUserId;
    @Column(name = "invite_email", nullable = false) private String inviteEmail;
    @Column(name = "status", nullable = false) private String status = "PENDING";
    @Column(name = "invite_token", unique = true) private String inviteToken;
    @Column(name = "invite_token_expires_at") private Instant inviteTokenExpiresAt;
    @Column(name = "invited_by") private UUID invitedBy;
    @Column(name = "invited_at", nullable = false, updatable = false) private Instant invitedAt;
    @Column(name = "accepted_at") private Instant acceptedAt;
    @Column(name = "revoked_by") private UUID revokedBy;
    @Column(name = "revoked_at") private Instant revokedAt;

    public static RecCandidatePortalGrant createInvite(UUID tenantId, UUID candidateId, String email, UUID invitedBy) {
        RecCandidatePortalGrant g = new RecCandidatePortalGrant();
        g.tenantId = tenantId;
        g.candidateId = candidateId;
        g.inviteEmail = email.toLowerCase().trim();
        g.invitedBy = invitedBy;
        g.invitedAt = Instant.now();
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        g.inviteToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        g.inviteTokenExpiresAt = Instant.now().plusSeconds(7L * 24 * 60 * 60);
        return g;
    }

    public boolean isInviteValid() {
        return "PENDING".equals(status) && inviteTokenExpiresAt != null && Instant.now().isBefore(inviteTokenExpiresAt);
    }

    public void acceptInvite(UUID portalUserId) {
        if (!isInviteValid()) throw new IllegalStateException("This invite has expired or has already been used");
        this.portalUserId = portalUserId;
        this.status = "ACTIVE";
        this.acceptedAt = Instant.now();
        this.inviteToken = null;
    }

    public void revoke(UUID by) {
        this.status = "REVOKED";
        this.revokedBy = by;
        this.revokedAt = Instant.now();
        this.inviteToken = null;
    }
}
