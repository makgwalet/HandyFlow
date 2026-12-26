package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.SupportAction;
import za.co.handyflow.platform.shared.SupportActionResult;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * For the only administrator of a company who lost both the phone and the recovery codes: nobody in the company can help them. Staff must have checked who
 * is asking. The person keeps their password, is signed out everywhere and is told by email, so that a wrong reset is noticed.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResetTwoStepAction implements SupportAction {

    private final UserRepository users;
    private final MfaService mfa;
    private final RefreshTokenSecuritySweep sessions;
    private final EmailService email;

    @Override public String key() { return "RESET_TWO_STEP_SIGN_IN"; }

    @Override public String label() { return "Reset two-step sign-in"; }

    @Override
    public String description() {
        return "For someone who lost their phone and their recovery codes, and has no other administrator to help. Check who is asking first: call them back on the number the company gave. "
                + "They keep their password, are signed out everywhere and get an email.";
    }

    @Override
    @Transactional
    public SupportActionResult execute(TenantId tenantId, UUID targetId, Map<String, String> params, UUID performedByAdminId) {
        if (targetId == null) return SupportActionResult.failure("targetId (the user's id) is required for this action");
        User user = users.findByIdAndTenantId(targetId, tenantId).orElse(null);
        if (user == null) return SupportActionResult.failure("No user with id " + targetId + " found for this tenant");
        if (!mfa.remove(targetId, Instant.now())) return SupportActionResult.failure("Two-step sign-in is not on for this person");
        sessions.revokeAllActiveSessionsForUser(targetId);
        email.send(user.getEmail(), "Your HandyFlow sign-in changed", EmailTemplates.twoStepChanged(user.getFirstName(),
                "HandyFlow support reset two-step sign-in for your account, because someone asked for it. Sign in with your password and set it up again."));
        log.info("Two-step sign-in reset by support userId={} tenant={} admin={}", targetId, tenantId, performedByAdminId);
        return SupportActionResult.success("Two-step sign-in was reset for " + user.getEmail());
    }
}
