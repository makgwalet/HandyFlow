package za.co.handyflow.platform.admin.application.internal;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** What a new admin password must be. Pure. The checks that need the hasher (not the old one, not the seeded one) are in the services. */
final class AdminPasswordRules {

    /** The hash V42 published in the source code. An account that still carries it is disabled by V1519 and its password is never accepted again. */
    static final String SEEDED_HASH = "$2a$12$LQv3c1yqBWVHxkd0LHAkCOYz6TtxMQJqhN8/LewdBpj6SvBq3rBqe";

    static final int MIN_LENGTH = 12;
    /** BCrypt reads no further than this many bytes. */
    static final int MAX_BYTES = 72;

    private AdminPasswordRules() {}

    /** What is wrong with it, or null. */
    static String problem(String password, String email) {
        if (password == null || password.isBlank() || password.length() < MIN_LENGTH) return "Use at least " + MIN_LENGTH + " characters.";
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) return "Use at most " + MAX_BYTES + " characters.";
        if (password.chars().distinct().count() < 5) return "Use a less repetitive password.";
        String name = email == null ? "" : email.split("@")[0].toLowerCase(Locale.ROOT);
        if (name.length() >= 4 && password.toLowerCase(Locale.ROOT).contains(name)) return "Do not use your e-mail name in the password.";
        return null;
    }
}
