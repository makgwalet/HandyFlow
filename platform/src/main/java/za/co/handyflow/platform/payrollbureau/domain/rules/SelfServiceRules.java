package za.co.handyflow.platform.payrollbureau.domain.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Employee self-service: who can be invited, how an invite is checked, and what a password must be.
 * An employee is invited by email, then proves who they are with the last four characters of their ID or passport number.
 */
public final class SelfServiceRules {
    private SelfServiceRules() {}

    public static final String INVITED = "INVITED";
    public static final String ACTIVE = "ACTIVE";
    public static final String REVOKED = "REVOKED";
    public static final String LOCKED = "LOCKED";

    public static final int MAX_ATTEMPTS = 5;
    public static final long INVITE_DAYS = 7;
    public static final int MIN_PASSWORD = 10;

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Why this employee cannot be invited, or null. */
    public static String inviteProblem(String email, String idNumber, String employeeStatus, boolean hasLiveAccess) {
        if (hasLiveAccess) return "This employee already has access. Switch it off first to send a new invite.";
        if (email == null || !EMAIL.matcher(email.trim()).matches()) return "The employee has no valid email address on file.";
        if (last4(idNumber) == null) return "The employee has no ID or passport number on file, so they cannot be identified.";
        if ("TERMINATED".equals(employeeStatus) || "INACTIVE".equals(employeeStatus)) return "Only current employees can be invited.";
        return null;
    }

    /** The last four characters of an ID or passport number, spaces ignored, upper case; null when there are fewer than four. */
    public static String last4(String idNumber) {
        if (idNumber == null) return null;
        String s = idNumber.replaceAll("\\s", "").toUpperCase();
        return s.length() < 4 ? null : s.substring(s.length() - 4);
    }

    /** Compares what the employee typed with the stored number without leaking where they differ. */
    public static boolean idMatches(String storedIdNumber, String supplied) {
        String expected = last4(storedIdNumber);
        String given = supplied == null ? null : supplied.replaceAll("\\s", "").toUpperCase();
        if (expected == null || given == null || given.length() != 4) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    /** Why this invite cannot be used now, or null. Expired, used, revoked and locked invites all say the same thing, so a guess learns nothing. */
    public static String registerProblem(String status, Instant expiresAt, Instant now) {
        if (!INVITED.equals(status) || expiresAt == null || !now.isBefore(expiresAt)) return "This invite link is not valid. Ask your employer's payroll bureau for a new one.";
        return null;
    }

    /** True when this many wrong ID checks lock the invite. */
    public static boolean locksAfter(int failedAttempts) { return failedAttempts >= MAX_ATTEMPTS; }

    public static String passwordProblem(String password, String email, String fullName) {
        if (password == null || password.length() < MIN_PASSWORD) return "The password must be at least " + MIN_PASSWORD + " characters.";
        if (password.length() > 100) return "The password is too long.";
        String lower = password.toLowerCase();
        if (email != null && !email.isBlank() && lower.contains(email.toLowerCase().split("@")[0]) && email.split("@")[0].length() >= 4) return "The password cannot contain your email name.";
        if (fullName != null) for (String part : fullName.toLowerCase().split("\\s+")) if (part.length() >= 4 && lower.contains(part)) return "The password cannot contain your name.";
        if (password.chars().distinct().count() < 5) return "Choose a password with more different characters.";
        return null;
    }

    /** A new invite token the employee gets by email; only its hash is stored. */
    public static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String hashToken(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Why this bank change cannot be asked for, or null. Only the employee's own bank details can change here. */
    public static String bankProblem(String bankName, String account, String branch) {
        if (bankName == null || bankName.trim().length() < 2 || bankName.trim().length() > 60) return "Enter the name of the bank.";
        if (account == null || !account.trim().matches("[0-9]{6,17}")) return "The account number is 6 to 17 digits.";
        if (branch == null || !branch.trim().matches("[0-9]{6}")) return "The branch code is 6 digits.";
        return null;
    }
}
