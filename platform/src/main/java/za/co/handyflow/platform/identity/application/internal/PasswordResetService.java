package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.PasswordResetToken;
import za.co.handyflow.platform.identity.domain.model.Tenant;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.identity.domain.repository.PasswordResetTokenRepository;
import za.co.handyflow.platform.identity.domain.repository.TenantRepository;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.dto.request.ForgotPasswordRequest;
import za.co.handyflow.platform.identity.dto.request.ResetPasswordRequest;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    private final TenantRepository            tenantRepository;
    private final UserRepository              userRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder             passwordEncoder;
    private final EmailService                emailService;
    private final RefreshTokenSecuritySweep    sessions;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.accounts.Accounts accounts;

    /** Optional so a hand-built service still works; without it (or with the lockout off) nothing extra happens. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LoginLockoutService               lockout;

    @org.springframework.beans.factory.annotation.Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String frontendUrl = FrontendLinks.DEFAULT;

    // ── Step 1: Request reset ─────────────────────────────────────────────────

    @Transactional
    public void requestReset(ForgotPasswordRequest req) {
        // WHY always return success even if email not found?
        // Prevents user enumeration attacks — attacker can't tell if an
        // email is registered by observing different responses.
        String email = req.email().toLowerCase().trim();
        // Without a company name every company that has the address gets its own link, because a password belongs to one of them.
        if (req.tenantSlug() == null || req.tenantSlug().isBlank()) {
            List<User> users = userRepository.findSignInsByEmail(email).stream().filter(User::isActive).limit(10).toList();
            if (users.isEmpty()) log.warn("Forgot password: unknown address");
            users = oneEach(users);
            boolean several = users.size() > 1;
            for (User u : users) tenantRepository.findById(u.getTenantId().getValue()).ifPresent(t -> send(t, u, several));
            return;
        }
        var tenant = tenantRepository.findBySlug(req.tenantSlug()).orElse(null);
        if (tenant == null) {
            log.warn("Forgot password: unknown slug={}", req.tenantSlug());
            return; // silently return — don't reveal slug doesn't exist
        }

        User user = userRepository.findByEmailAndTenantId(email, tenant.getTenantId()).orElse(null);
        if (user == null) {
            log.warn("Forgot password: unknown address in tenant={}", tenant.getSlug());
            return; // silently return — don't reveal email doesn't exist
        }

        if (!user.isActive()) {
            log.warn("Forgot password: inactive user={}", user.getId());
            return; // don't allow reset for deactivated accounts
        }
        send(tenant, user, false);
    }

    /** Linked companies have one password, so one link is enough for them. */
    private List<User> oneEach(List<User> users) {
        if (accounts == null) return users;
        java.util.Set<java.util.UUID> covered = new java.util.HashSet<>();
        List<User> out = new java.util.ArrayList<>();
        for (User u : users) if (!covered.contains(u.getId())) { out.add(u); accounts.sharing(u.getId()).forEach(m -> covered.add(m.userId())); }
        return out;
    }

    private void send(Tenant tenant, User user, boolean nameCompany) {
        // Invalidate any existing unused tokens for this user
        resetTokenRepository.invalidateAllForUser(user.getId());

        // Create new token
        PasswordResetToken prt = PasswordResetToken.create(user.getId(), tenant.getId());
        resetTokenRepository.save(prt);

        // Send reset email
        // FIX: was a bare, unstyled inline HTML string — the only
        // transactional email in the platform not using the shared
        // wrap()/.btn template every other email is built with. See
        // EmailTemplates.passwordReset()'s own comment for the full
        // reasoning, including the 30-minutes-vs-1-hour discrepancy this
        // was found alongside (this email's "1 hour" was already correct
        // — confirmed directly against PasswordResetToken.create()'s
        // actual 3600-second expiry; the frontend copy was wrong instead).
        String link    = FrontendLinks.to(frontendUrl, "/reset-password?token=" + prt.getToken());
        String subject = "Reset your HandyFlow password" + (nameCompany ? " for " + tenant.getName() : "");
        String html    = EmailTemplates.passwordReset(user.getFirstName(), link);

        try {
            emailService.send(user.getEmail(), subject, html);
            log.info("Password reset email sent user={} tenant={}", user.getId(), tenant.getSlug());
        } catch (Exception e) {
            log.error("Failed to send reset email user={}: {}", user.getId(), e.getMessage());
        }
    }

    // ── Step 2: Reset password ────────────────────────────────────────────────

    @Transactional
    public void resetPassword(ResetPasswordRequest req) {
        PasswordResetToken prt = resetTokenRepository.findByToken(req.token())
                .orElseThrow(() -> new HandyFlowException(
                        "Invalid or expired reset link",
                        HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN"));

        if (!prt.isValid()) {
            throw new HandyFlowException(
                    prt.isExpired()
                            ? "This reset link has expired. Please request a new one."
                            : "This reset link has already been used.",
                    HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN");
        }

        TenantId tenantId = TenantId.of(prt.getTenantId());
        User user = userRepository.findByIdAndTenantId(prt.getUserId(), tenantId)
                .orElseThrow(() -> new HandyFlowException(
                        "User not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));

        if (!user.isActive()) {
            throw new HandyFlowException(
                    "This account has been deactivated",
                    HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE");
        }

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);

        prt.markUsed();
        resetTokenRepository.save(prt);

        // Whoever knew the old password may still be signed in: end every session (H9).
        // One password for all companies of the person, so it ends their sessions and sign-in pauses in all of them.
        java.util.List<za.co.handyflow.platform.identity.accounts.Accounts.Membership> all = accounts == null
                ? java.util.List.of(new za.co.handyflow.platform.identity.accounts.Accounts.Membership(user.getId(), prt.getTenantId())) : accounts.sharing(user.getId());
        if (accounts != null) {
            userRepository.flush();
            accounts.passwordChanged(user.getId(), user.getPasswordHash(), java.time.Instant.now());
        }
        for (var m : all) sessions.revokeAllActiveSessionsForUser(m.userId());

        // A reset link goes to the mailbox of the account, so it proves who is asking: any pause after wrong passwords ends now. The reset is already
        // done, so a failure here must never undo it.
        if (lockout != null) {
            try { for (var m : all) lockout.succeeded(m.tenantId(), user.getEmail()); }
            catch (RuntimeException e) { log.warn("Sign-in pause could not be cleared after a password reset ({})", e.getClass().getSimpleName()); }
        }

        // NEW: previously nothing sent here at all — a password could be
        // reset with no confirmation to the account owner, and no way
        // for them to notice if it wasn't actually them. Wrapped
        // defensively since the reset itself is already complete by this
        // point; a failed send here must never undo that.
        try {
            emailService.send(user.getEmail(),
                    "Your HandyFlow password was changed",
                    EmailTemplates.passwordChanged(user.getFirstName()));
        } catch (Exception e) {
            log.error("Failed to send password-changed confirmation to={}: {}", user.getEmail(), e.getMessage());
        }

        log.info("Password reset successful for userId={}", user.getId());
    }
}