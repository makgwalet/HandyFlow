package za.co.handyflow.platform.auditor.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.auditor.domain.model.AuditorAccessGrant;
import za.co.handyflow.platform.auditor.domain.repository.AuditorAccessGrantRepository;
import za.co.handyflow.platform.auditor.dto.AuditorPortalAuthResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;

/**
 * Direct mirror of the confirmed-real portal auth pattern
 * (Accountant/Booking Agency/Recruitment Agency/Payroll Bureau).
 * shared.PortalUser/PortalJwtService/PortalUserRepository ARE confirmed
 * real, genuinely shared, portal-type-agnostic (read directly from real
 * source earlier this session). FIX from the previous version: the
 * return type is now AuditorPortalAuthResponse (a local DTO in this
 * module's own dto package), not shared.PortalAuthResponse — that class
 * doesn't exist; the compiler confirmed it directly. Every other portal
 * auth service almost certainly defines its own local equivalent the
 * same way, matching the frontend's own per-portal interface convention.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditorPortalAuthService {

    private final PortalUserRepository portalUserRepo;
    private final AuditorAccessGrantRepository grantRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;

    @Transactional
    public AuditorPortalAuthResponse registerViaInvite(String inviteToken, String password, String fullName) {
        AuditorAccessGrant grant = TenantSession.enter(grantRepo.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE")), AuditorAccessGrant::getTenantId);

        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }

        PortalUser user = PortalAccounts.forInvite(portalUserRepo, passwordEncoder, grant.getInviteEmail(), password, fullName);

        grant.acceptInvite(user.getId());
        grantRepo.save(grant);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Auditor portal user registered via invite: {}", user.getEmail());
        return new AuditorPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }

    public record AcceptedInvite(java.util.UUID tenantId, java.util.UUID engagementId) {}

    /** An auditor who already has a portal account takes up a further invite. The invite must have been sent to the signed-in account's email. */
    @Transactional
    public AcceptedInvite acceptInviteWithExistingAccount(java.util.UUID portalUserId, String inviteToken) {
        AuditorAccessGrant grant = TenantSession.enter(grantRepo.findByInviteToken(inviteToken == null ? "" : inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE")), AuditorAccessGrant::getTenantId);
        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }
        PortalUser user = portalUserRepo.findById(portalUserId)
                .orElseThrow(() -> new HandyFlowException("Please sign in again", HttpStatus.UNAUTHORIZED, "NOT_SIGNED_IN"));
        String problem = AuditorInviteRules.acceptProblem(grant.getInviteEmail(), user.getEmail(), user.isActive());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "INVITE_EMAIL_MISMATCH");
        grant.acceptInvite(user.getId());
        grantRepo.save(grant);
        log.info("Auditor portal user {} accepted a further invite", user.getEmail());
        return new AcceptedInvite(grant.getTenantId(), grant.getEngagementId());
    }

    @Transactional
    public AuditorPortalAuthResponse login(String email, String password) {
        PortalUser user = PortalAccounts.signIn(portalUserRepo, passwordEncoder, email, password);

        user.recordLogin();
        portalUserRepo.save(user);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Auditor portal login: {}", user.getEmail());
        return new AuditorPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }
}