package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.LoginLockoutRules;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.accounts.Accounts;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.verified.VerifiedEmail;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What a person does about their own sign-in, and an administrator for someone who lost their phone. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSecurity {

    /**
     * What still waits for this person, for the notices at the top of the web app.
     *
     * @param emailCheckFrom from when an unverified address stops them from inviting, sending and paying; null: now, or it is verified
     * @param documents      versions they still have to accept
     */
    public record Attention(boolean emailVerified, Instant emailCheckFrom, MfaService.Status twoStep, List<LegalDocuments.Document> documents) {}

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final MfaService mfa;
    private final VerifiedEmail verified;
    private final LegalDocuments legal;
    private final EmailVerificationService verification;
    private final EmailService email;
    private final AccessAuditService audit;
    private final LoginLockoutService lockout;
    private final RefreshTokenSecuritySweep sessions;
    private final Accounts accounts;

    @Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String frontendUrl = FrontendLinks.DEFAULT;

    @Transactional(readOnly = true)
    public Attention attention(TenantId tenant, UUID userId) {
        User user = find(tenant, userId);
        VerifiedEmail.State state = verified.of(tenant.getValue(), userId);
        return new Attention(state.verified(), state.verified() ? null : state.from(), mfa.status(userId, user.getPermissionNames()), legal.pending(userId));
    }

    @Transactional
    public void sendVerification(TenantId tenant, UUID userId) {
        User user = find(tenant, userId);
        if (user.isEmailVerified()) throw new HandyFlowException("Your address is confirmed already.", HttpStatus.CONFLICT, "ALREADY_VERIFIED");
        String link = FrontendLinks.to(frontendUrl, "/verify-email?token=" + verification.createToken(userId, tenant.getValue()));
        email.send(user.getEmail(), "Confirm your email address", EmailTemplates.resendVerificationEmail(user.getFirstName(), link));
    }

    /** @param code of the app that is used now, or a recovery code; only when two-step sign-in is on already, to move to another phone */
    @Transactional
    public MfaService.Setup beginTwoStep(TenantId tenant, UUID userId, String password, String code) {
        User user = withPassword(tenant, userId, password);
        boolean on = mfa.status(userId, Set.of()).on();
        if (on) mfa.check(userId, code, Instant.now());
        return mfa.begin(tenant.getValue(), userId, user.getEmail(), on);
    }

    @Transactional
    public List<String> confirmTwoStep(TenantId tenant, UUID userId, String code) {
        User user = find(tenant, userId);
        List<String> codes = mfa.confirm(userId, code, Instant.now());
        changed(tenant, user, "TWO_STEP_ON", "Two-step sign-in is on for your HandyFlow account. From now on you need a code from your authenticator app to sign in.");
        return codes;
    }

    @Transactional
    public List<String> newRecoveryCodes(TenantId tenant, UUID userId, String password, String code) {
        User user = withPassword(tenant, userId, password);
        mfa.check(userId, code, Instant.now());
        List<String> codes = mfa.newCodes(userId);
        changed(tenant, user, "TWO_STEP_NEW_CODES", "New recovery codes were made for your HandyFlow account. The old ones no longer work.");
        return codes;
    }

    @Transactional
    public void turnOffTwoStep(TenantId tenant, UUID userId, String password, String code) {
        User user = withPassword(tenant, userId, password);
        if (mfa.status(userId, user.getPermissionNames()).required())
            throw new HandyFlowException("Your role needs two-step sign-in, so it cannot be turned off. You can move it to another phone.", HttpStatus.CONFLICT, "MFA_REQUIRED_BY_ROLE");
        mfa.check(userId, code, Instant.now());
        mfa.remove(userId, Instant.now());
        changed(tenant, user, "TWO_STEP_OFF", "Two-step sign-in was turned off for your HandyFlow account.");
    }

    /** For someone who lost both the phone and the recovery codes. They are signed out everywhere, are told by email, and get the grace period to set it up again. */
    @Transactional
    public void resetTwoStep(TenantId tenant, UUID callerId, UUID userId) {
        if (userId.equals(callerId)) throw new HandyFlowException("You cannot do this for yourself. Use a recovery code, or ask another administrator.", HttpStatus.FORBIDDEN, "FORBIDDEN");
        User user = find(tenant, userId);
        GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(), user.getPermissionNames(), "reset the sign-in of someone who has more access than you");
        if (!mfa.remove(userId, Instant.now())) throw new HandyFlowException("Two-step sign-in is not on for this person.", HttpStatus.CONFLICT, "MFA_NOT_ON");
        sessions.revokeAllActiveSessionsForUser(userId);
        changed(tenant, user, "TWO_STEP_RESET", "An administrator of your company reset two-step sign-in for your HandyFlow account. Sign in with your password and set it up again.");
    }

    @Transactional(readOnly = true)
    public List<Accounts.Company> companies(TenantId tenant, UUID userId) { return accounts.companies(find(tenant, userId).getId()); }

    /**
     * Links another company with the same confirmed address, once its own password is typed. Wrong ones count toward that company's sign-in pause, as they
     * would on the sign-in page. From then on the password of this account opens both.
     */
    @Transactional(noRollbackFor = HandyFlowException.class)
    public List<Accounts.Company> linkCompany(TenantId tenant, UUID userId, UUID membershipId, String password) {
        User user = find(tenant, userId);
        Accounts.Offer o = accounts.offer(userId, membershipId);
        int wait = lockout.minutesLeft(o.tenantId(), o.email());
        if (wait == 0 && (password == null || !passwords.matches(password, o.passwordHash()))) {
            wait = lockout.failed(o.tenantId(), o.email());
            if (wait == 0) throw new HandyFlowException("That is not the password you use for that company.", HttpStatus.UNPROCESSABLE_ENTITY, "PASSWORD_WRONG");
        }
        if (wait > 0) throw new HandyFlowException(LoginLockoutRules.lockedMessage(wait), HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED");
        accounts.link(userId, membershipId);
        lockout.succeeded(o.tenantId(), o.email());
        // Its password changed, so its open sessions end, as after any change of password.
        sessions.revokeAllActiveSessionsForUser(membershipId);
        changed(tenant, user, "ACCOUNT_LINKED", "Another company was linked to your HandyFlow account. You now use one password for both, and can switch between them without signing in again.");
        audit.record(TenantId.of(o.tenantId()), "ACCOUNT_LINKED", "USER", membershipId, o.email(), null, Map.of());
        return accounts.companies(userId);
    }

    @Transactional
    public List<Accounts.Company> unlinkCompany(TenantId tenant, UUID userId, UUID membershipId, String password) {
        User user = withPassword(tenant, userId, password);
        Accounts.Membership other = accounts.unlink(userId, membershipId);
        changed(tenant, user, "ACCOUNT_UNLINKED", "A company was taken out of your HandyFlow account. You sign in to it separately now, for the moment with the same password.");
        audit.record(TenantId.of(other.tenantId()), "ACCOUNT_UNLINKED", "USER", membershipId, user.getEmail(), null, Map.of());
        return accounts.companies(userId);
    }

    private void changed(TenantId tenant, User user, String action, String words) {
        audit.record(tenant, action, "USER", user.getId(), user.getEmail(), null, Map.of());
        email.send(user.getEmail(), "Your HandyFlow sign-in changed", EmailTemplates.twoStepChanged(user.getFirstName(), words));
    }

    /** Someone at an unlocked computer has the session, but not the password. */
    private User withPassword(TenantId tenant, UUID userId, String password) {
        User user = find(tenant, userId);
        int wait = lockout.minutesLeft(tenant.getValue(), user.getEmail());
        if (wait == 0) {
            if (password != null && passwords.matches(password, user.getPasswordHash())) return user;
            wait = lockout.failed(tenant.getValue(), user.getEmail());
        }
        if (wait > 0) throw new HandyFlowException(LoginLockoutRules.lockedMessage(wait), HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED");
        throw new HandyFlowException("That is not your password.", HttpStatus.UNPROCESSABLE_ENTITY, "PASSWORD_WRONG");
    }

    private User find(TenantId tenant, UUID userId) {
        return users.findByIdAndTenantId(userId, tenant).orElseThrow(() -> new HandyFlowException("User not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }
}
