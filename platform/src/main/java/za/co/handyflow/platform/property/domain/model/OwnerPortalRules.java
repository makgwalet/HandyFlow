package za.co.handyflow.platform.property.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Small pure rules for the owner portal (PR-21). */
public final class OwnerPortalRules {
    private OwnerPortalRules() {}

    public static final int MIN_PASSWORD = 10;

    /** Null when the password is acceptable, otherwise the reason in plain words. */
    public static String passwordProblem(String pw) {
        if (pw == null || pw.length() < MIN_PASSWORD) return "Choose a password of at least " + MIN_PASSWORD + " characters.";
        if (pw.chars().distinct().count() < 4) return "Choose a password with more variety in it.";
        return null;
    }

    /** SHA-256 of an invite token as 64 hex characters. Only the hash is stored. */
    public static String tokenHash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
