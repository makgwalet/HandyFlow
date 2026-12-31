package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalDoor;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalPasswordResetService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;

import java.util.UUID;

/**
 * The password of a portal login, for every portal. One person has one portal login for all of them, so this does not belong to a module and
 * says nothing about what the person may see: each module still checks its own grants.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortalAccountService {

    private final PortalUserRepository users;
    private final PortalPasswordResetService resets;
    private final PortalJwtService jwt;
    private final PasswordEncoder encoder;
    private final EmailService email;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    /** Always ends quietly, known email or not, so it cannot be used to find out who has a login. */
    @Transactional
    public void forgotPassword(PortalDoor door, String address) {
        PortalUser user = users.findByEmail(address.toLowerCase().trim()).filter(PortalUser::isActive).orElse(null);
        if (user == null) {
            log.info("Portal password reset asked at {} for an unknown or disabled login", door.key());
            return;
        }
        String link = frontendUrl + "/portal-login/" + door.key() + "/reset-password?token=" + resets.issue(user.getId());
        try {
            email.send(user.getEmail(), "Reset your password for the " + door.title(), EmailTemplates.portalPasswordReset(user.getFullName(), door.title(), link));
        } catch (Exception e) {
            log.error("Could not send the portal password reset email: {}", e.getMessage());
        }
    }

    @Transactional
    public void resetPassword(PortalDoor door, String token, String newPassword) {
        longEnough(newPassword, door.minPassword());
        resets.reset(token, newPassword);
    }

    /** Ends every other sign-in of this person and gives back a token for this one. */
    @Transactional
    public String changePassword(UUID portalUserId, PortalDoor door, String current, String next) {
        PortalUser user = users.findById(portalUserId).filter(PortalUser::isActive)
                .orElseThrow(() -> new HandyFlowException("Please sign in again", HttpStatus.UNAUTHORIZED, "NOT_SIGNED_IN"));
        if (!encoder.matches(current, user.getPasswordHash())) {
            throw new HandyFlowException("Your current password is not right", HttpStatus.BAD_REQUEST, "WRONG_PASSWORD");
        }
        longEnough(next, door.minPassword());
        if (encoder.matches(next, user.getPasswordHash())) {
            throw new HandyFlowException("Choose a password that differs from the current one", HttpStatus.BAD_REQUEST, "SAME_PASSWORD");
        }
        user.changePasswordHash(encoder.encode(next));
        users.save(user);
        log.info("Portal password changed for {}", user.getId());
        return jwt.generateToken(user.getId(), user.getEmail());
    }

    private static void longEnough(String password, int min) {
        if (password.length() < min) {
            throw new HandyFlowException("Choose a password of at least " + min + " characters", HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
        }
    }
}
