package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookkeeping.domain.model.BkPortalAccessGrant;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkPortalAccessGrantRepository;
import za.co.handyflow.platform.bookkeeping.dto.BkPortalAuthResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;

/**
 * Deliberately named BkPortalAuthService, not a generic "PortalAuthService"
 * — handles accepting invites TO THIS MODULE specifically, using the shared
 * PortalUser identity underneath. Direct mirror of {@code
 * FmPortalAuthService}/{@code TrainProvPortalAuthService}, confirmed
 * identical in shape by direct source read.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkPortalAuthService {

    private final PortalUserRepository portalUserRepo;
    private final BkPortalAccessGrantRepository grantRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;

    @Transactional
    public BkPortalAuthResponse registerViaInvite(String inviteToken, String password, String fullName) {
        BkPortalAccessGrant grant = TenantSession.enter(grantRepo.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE")), BkPortalAccessGrant::getTenantId);

        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }

        PortalUser user = PortalAccounts.forInvite(portalUserRepo, passwordEncoder, grant.getInviteEmail(), password, fullName);

        grant.acceptInvite(user.getId());
        grantRepo.save(grant);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Bookkeeping portal user registered via invite: {}", user.getEmail());
        return new BkPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public BkPortalAuthResponse login(String email, String password) {
        PortalUser user = PortalAccounts.signIn(portalUserRepo, passwordEncoder, email, password);

        user.recordLogin();
        portalUserRepo.save(user);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Bookkeeping portal login: {}", user.getEmail());
        return new BkPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }
}
