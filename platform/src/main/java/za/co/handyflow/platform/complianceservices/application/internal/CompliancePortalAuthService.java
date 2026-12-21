package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.CompliancePortalGrant;
import za.co.handyflow.platform.complianceservices.domain.repository.CompliancePortalGrantRepository;
import za.co.handyflow.platform.complianceservices.dto.PortalDtos.AuthResponse;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalPasswordResetService;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;

import org.springframework.beans.factory.annotation.Value;

import java.time.Instant;
import java.util.Optional;

/**
 * Accepting an invite and signing in, on the shared portal identity. A person who already has a portal login (from
 * another module or another practice) proves it with their existing password before the invite is attached to it, so
 * an invite cannot be used to attach access to someone else's account.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompliancePortalAuthService {

    private final PortalUserRepository portalUsers;
    private final CompliancePortalGrantRepository grants;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService jwt;
    private final PortalPasswordResetService resets;
    private final EmailService emailService;
    private final CsClientMailer mailer;

    @Value("${app.frontend.url}")
    private String frontendUrl;

    @Transactional
    public AuthResponse register(String inviteToken, String password, String fullName) {
        CompliancePortalGrant grant = grants.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException("This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE"));
        if (!grant.isInviteValid(Instant.now())) {
            throw new HandyFlowException("This invite link has expired or has already been used", HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }
        Optional<PortalUser> existing = portalUsers.findByEmail(grant.getInviteEmail());
        PortalUser user;
        if (existing.isPresent()) {
            user = existing.get();
            if (!user.isActive()) throw new HandyFlowException("This account has been disabled", HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
            if (!passwordEncoder.matches(password, user.getPasswordHash())) {
                throw new HandyFlowException("An account already exists for this email. Enter your existing password to accept this invite", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
            }
        } else {
            user = portalUsers.save(PortalUser.create(grant.getInviteEmail(), passwordEncoder.encode(password), fullName.trim()));
        }
        try {
            grant.accept(user.getId(), Instant.now());
        } catch (IllegalStateException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }
        grants.save(grant);
        log.info("Compliance portal invite accepted by {}", user.getEmail());
        return new AuthResponse(jwt.generateToken(user.getId(), user.getEmail()), user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public AuthResponse login(String email, String password) {
        PortalUser user = portalUsers.findByEmail(email.toLowerCase().trim())
                .orElseThrow(() -> new HandyFlowException("Invalid email or password", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS"));
        if (!user.isActive()) throw new HandyFlowException("This account has been disabled", HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
        if (!passwordEncoder.matches(password, user.getPasswordHash())) throw new HandyFlowException("Invalid email or password", HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        user.recordLogin();
        portalUsers.save(user);
        return new AuthResponse(jwt.generateToken(user.getId(), user.getEmail()), user.getId(), user.getEmail(), user.getFullName());
    }

    /**
     * Always returns quietly, whether or not the email has an account here, so it cannot be used to find out who is registered.
     * Only people with a live client-portal invite or login at a practice are sent a link.
     */
    @Transactional
    public void requestPasswordReset(String email) {
        PortalUser user = portalUsers.findByEmail(email.toLowerCase().trim()).orElse(null);
        if (user == null || !user.isActive() || grants.findActiveForUser(user.getId()).isEmpty()) {
            log.info("Compliance portal password reset asked for an unknown, disabled or unlinked account");
            return;
        }
        String link = frontendUrl + "/compliance-services/portal/auth/reset-password?token=" + resets.issue(user.getId());
        // one practice per link is not known (a login can serve several), so name the practice of the first live grant
        TenantId tenant = TenantId.of(grants.findActiveForUser(user.getId()).get(0).getTenantId());
        String practice = mailer.practiceName(tenant);
        try {
            if (!mailer.send(tenant, user.getEmail(), CsClientEmails.resetSubject(practice), CsClientEmails.reset(practice, user.getFullName(), link))) {
                emailService.send(user.getEmail(), CsClientEmails.resetSubject(practice), EmailTemplates.passwordReset(user.getFullName(), link));
            }
        } catch (Exception e) {
            log.error("Could not send compliance portal reset email: {}", e.getMessage());
        }
    }

    @Transactional
    public void resetPassword(String token, String newPassword) {
        resets.reset(token, newPassword);
    }
}
