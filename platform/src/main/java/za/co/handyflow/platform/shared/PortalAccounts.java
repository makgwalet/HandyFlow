package za.co.handyflow.platform.shared;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

/**
 * The two moments every client portal has in common: signing in, and taking up an invitation. One person has one portal login
 * ({@link PortalUser}, by email) for every portal, so both work the same way in all of them. What the person may then see stays with the
 * module's own grants.
 */
public final class PortalAccounts {

    /** The least for any portal login. Some portals ask for more, see {@link PortalDoor}. */
    public static final int MIN_PASSWORD = 8;
    /** The answer to a wrong email and to a wrong password. */
    private static final String WRONG = "Invalid email or password";
    /** A real hash of nothing in particular: an unknown email then takes as long as a known one. */
    private static final String NOBODY = "$2a$12$EMNSg2tUk7J7FVSbXen/v.B8HpSOCZ5/MgasWVzikqFjznYnfZWVu";

    private PortalAccounts() {}

    /** The person, or 401. That a login is switched off is said only to someone who knows its password. */
    public static PortalUser signIn(PortalUserRepository users, PasswordEncoder encoder, String email, String password) {
        Optional<PortalUser> found = users.findByEmail(email == null ? "" : email.toLowerCase().trim());
        boolean right = password != null && encoder.matches(password, found.map(PortalUser::getPasswordHash).orElse(NOBODY));
        if (found.isEmpty() || !right) throw new HandyFlowException(WRONG, HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS");
        return active(found.get());
    }

    /**
     * The login behind an invitation. Someone new gets one with this password and name. Someone who already has a portal login, from this
     * portal or another, proves it with that login's password, so an invitation never opens another person's account and never leaves them
     * stuck. The page asks for that password when it gets ACCOUNT_EXISTS.
     */
    public static PortalUser forInvite(PortalUserRepository users, PasswordEncoder encoder, String inviteEmail, String password, String fullName) {
        Optional<PortalUser> found = users.findByEmail(inviteEmail.toLowerCase().trim());
        if (found.isEmpty()) {
            if (fullName == null || fullName.isBlank()) throw new HandyFlowException("Your name is required", HttpStatus.BAD_REQUEST, "NAME_REQUIRED");
            if (password == null || password.length() < MIN_PASSWORD) {
                throw new HandyFlowException("Choose a password of at least " + MIN_PASSWORD + " characters", HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
            }
            PortalUser created = PortalUser.create(inviteEmail, encoder.encode(password), fullName.trim());
            users.save(created);
            return created;
        }
        if (password == null || !encoder.matches(password, found.get().getPasswordHash())) {
            throw new HandyFlowException("An account already exists for this email. Enter its current password to accept this invite.",
                    HttpStatus.CONFLICT, "ACCOUNT_EXISTS");
        }
        PortalUser user = active(found.get());
        user.recordLogin();
        users.save(user);
        return user;
    }

    private static PortalUser active(PortalUser user) {
        if (!user.isActive()) throw new HandyFlowException("This account has been disabled", HttpStatus.UNAUTHORIZED, "ACCOUNT_DISABLED");
        return user;
    }
}
