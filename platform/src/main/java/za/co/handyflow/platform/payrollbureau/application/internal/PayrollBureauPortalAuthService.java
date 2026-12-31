package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.PayPortalAccessGrant;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayPortalAccessGrantRepository;
import za.co.handyflow.platform.payrollbureau.dto.PortalAuthResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;

/**
 * Direct structural mirror of accountant.AccountantPortalAuthService —
 * that class's own Javadoc explicitly warns against building one
 * generic "god service" for every module's invite flows instead of each
 * module owning its own small one, which is exactly what this is.
 * Deliberately does NOT include acceptAdditionalInvite() from the
 * accountant version — that's real functionality (letting an
 * already-logged-in portal user accept a second invite without
 * re-registering), left out of this first pass rather than
 * half-implemented; add it the same way if/when needed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollBureauPortalAuthService {

    private final PortalUserRepository portalUserRepo;
    private final PayPortalAccessGrantRepository grantRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;

    @Transactional
    public PortalAuthResponse registerViaInvite(String inviteToken, String password, String fullName) {
        PayPortalAccessGrant grant = TenantSession.enter(grantRepo.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE")), PayPortalAccessGrant::getTenantId);

        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }

        PortalUser user = PortalAccounts.forInvite(portalUserRepo, passwordEncoder, grant.getInviteEmail(), password, fullName);

        grant.acceptInvite(user.getId());
        grantRepo.save(grant);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Payroll bureau portal user registered via invite: {}", user.getEmail());
        return new PortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public PortalAuthResponse login(String email, String password) {
        PortalUser user = PortalAccounts.signIn(portalUserRepo, passwordEncoder, email, password);

        user.recordLogin();
        portalUserRepo.save(user);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("Payroll bureau portal login: {}", user.getEmail());
        return new PortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }
}