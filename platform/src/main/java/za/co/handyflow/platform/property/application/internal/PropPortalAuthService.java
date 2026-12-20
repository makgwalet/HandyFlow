package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.property.domain.model.PropPortalAccessGrant;
import za.co.handyflow.platform.property.domain.repository.PropPortalAccessGrantRepository;
import za.co.handyflow.platform.property.dto.PortalAuthResponse;

/**
 * Direct mirror of WhsePortalAuthService/CollAgencyPortalAuthService —
 * shared.PortalUser/PortalJwtService/PortalUserRepository are genuinely
 * shared, portal-type-agnostic identity infrastructure; what a logged-in
 * user can actually see is entirely governed by PropPortalAccessGrant,
 * never by this class. Deliberately has no acceptAdditionalInvite() in
 * this first pass, same call made for every sibling module.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PropPortalAuthService {

    private final PortalUserRepository portalUserRepo;
    private final PropPortalAccessGrantRepository grantRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;

    @Transactional
    public PortalAuthResponse registerViaInvite(String inviteToken, String password, String fullName) {
        PropPortalAccessGrant grant = grantRepo.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE"));

        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }

        // Someone who already has a portal account (another lease, or another HandyFlow portal) accepts with their existing
        // password instead of being locked out.
        var existing = portalUserRepo.findByEmail(grant.getInviteEmail());
        if (existing.isPresent()) {
            PortalUser u = existing.get();
            if (!u.isActive()) {
                throw new HandyFlowException("This account has been disabled", HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
            }
            if (!passwordEncoder.matches(password, u.getPasswordHash())) {
                throw new HandyFlowException("An account already exists for this email. Enter its current password to accept this invite.",
                        HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
            }
            grant.acceptInvite(u.getId());
            grantRepo.save(grant);
            u.recordLogin();
            portalUserRepo.save(u);
            log.info("[Property] Invite accepted by existing portal user: {}", u.getEmail());
            return new PortalAuthResponse(portalJwtService.generateToken(u.getId(), u.getEmail()), u.getId(), u.getEmail(), u.getFullName());
        }

        PortalUser user = PortalUser.create(grant.getInviteEmail(), passwordEncoder.encode(password), fullName);
        portalUserRepo.save(user);

        grant.acceptInvite(user.getId());
        grantRepo.save(grant);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("[Property] Portal user registered via invite: {}", user.getEmail());
        return new PortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public PortalAuthResponse login(String email, String password) {
        PortalUser user = portalUserRepo.findByEmail(email.toLowerCase().trim())
                .orElseThrow(() -> new HandyFlowException(
                        "Invalid email or password", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS"));

        if (!user.isActive()) {
            throw new HandyFlowException("This account has been disabled", HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new HandyFlowException("Invalid email or password", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        }

        user.recordLogin();
        portalUserRepo.save(user);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("[Property] Portal login: {}", user.getEmail());
        return new PortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }
}
