package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;

/** Rules for the one-time links a firm gives to the party it asks to confirm. Pure, so tested without Spring or a database. */
public final class ConfirmationLinkRules {

    private ConfirmationLinkRules() {}

    public static final int DEFAULT_DAYS = 30;
    public static final int MAX_DAYS = 90;

    public static String newToken() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static boolean looksLikeToken(String t) { return t != null && t.matches("[A-Za-z0-9_-]{43}"); }

    public static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest((token == null ? "" : token).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Instant expiry(Instant now, Integer days) { return now.plus(days == null ? DEFAULT_DAYS : days, ChronoUnit.DAYS); }

    public static String createProblem(String confirmationStatus, boolean hasActiveLink, Integer days, boolean showAmount, BigDecimal bookAmount) {
        if (!"SENT".equals(confirmationStatus) && !"NO_REPLY".equals(confirmationStatus)) return "A link can only be made for a confirmation that has been sent";
        if (hasActiveLink) return "This confirmation already has a live link. Cancel it first to make a new one";
        if (days != null && (days < 1 || days > MAX_DAYS)) return "Days must be from 1 to " + MAX_DAYS;
        if (showAmount && bookAmount == null) return "There is no amount on this confirmation to show";
        return null;
    }

    /** Why a link cannot be used now, or null when it can. A single message, so a guesser learns nothing about which links exist. */
    public static String openProblem(String linkStatus, Instant expiresAt, Instant now, String confirmationStatus) {
        if (linkStatus == null || !"ACTIVE".equals(linkStatus) || expiresAt == null || !expiresAt.isAfter(now)
                || !("SENT".equals(confirmationStatus) || "NO_REPLY".equals(confirmationStatus))) return "This link is no longer open";
        return null;
    }

    public static String answerProblem(Boolean agrees, BigDecimal amount, boolean amountShown, String name, String role, String comment) {
        if (agrees == null) return "Say whether the balance is correct";
        if (name == null || name.isBlank()) return "Give your name";
        if (name.trim().length() > 200) return "The name is too long (200 characters at most)";
        if (role != null && role.trim().length() > 200) return "The position is too long (200 characters at most)";
        if (comment != null && comment.length() > 2000) return "The comment is too long (2 000 characters at most)";
        if ((!amountShown || !agrees) && amount == null) return "Enter the amount you confirm";
        if (amount != null && amount.abs().compareTo(new BigDecimal("9999999999999.99")) > 0) return "The amount is too large";
        if (!agrees && (comment == null || comment.isBlank())) return "Say briefly why it differs";
        return null;
    }

    /** What goes into the register when the firm accepts: the books amount when the party agreed to a shown amount, otherwise the amount given. */
    public static BigDecimal amountToRecord(boolean agrees, boolean amountShown, BigDecimal bookAmount, BigDecimal given) {
        return agrees && amountShown && bookAmount != null ? bookAmount : given;
    }

    public static String reviewProblem(String reviewStatus, String action, String note) {
        if (!"PENDING".equals(reviewStatus)) return "This answer has already been reviewed";
        if ("dismiss".equals(action) && (note == null || note.isBlank())) return "Say why the answer is set aside";
        return null;
    }

    // ---- email ----

    public static String emailProblem(String email) {
        if (email == null || email.isBlank()) return null;
        String e = email.trim();
        if (e.length() > 254) return "The email address is too long";
        if (!e.matches("[A-Za-z0-9._%+'-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")) return "That does not look like an email address";
        return null;
    }

    public static String emailSubject(String firmName) {
        String f = firmName == null || firmName.isBlank() ? "an audit firm" : firmName.replaceAll("[\\r\\n]+", " ").trim();
        return "Audit confirmation request from " + f;
    }

    /** The message carries who is asking, about whom, and the link; nothing from the working papers. Names are escaped. */
    public static String emailHtml(String firmName, String clientName, String partyName, String accountRef, String url, java.time.LocalDate until) {
        String firm = esc(firmName == null || firmName.isBlank() ? "An audit firm" : firmName);
        return "<p>" + firm + " is auditing " + esc(clientName) + " and asks " + esc(partyName) + " to confirm a balance"
                + (accountRef == null || accountRef.isBlank() ? "" : " for account " + esc(accountRef)) + ".</p>"
                + "<p><a href=\"" + esc(url) + "\">Open the confirmation request</a></p>"
                + "<p>The link works once and stays open until " + until + ". Please only answer if you can speak for " + esc(partyName) + ". If you were not expecting this, you can ignore the message.</p>";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
