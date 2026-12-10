package za.co.handyflow.platform.auditpractice.application.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Random;
import java.util.UUID;

/** Rules for linking a firm's client to the client's own business, by consent. Pure, so tested without Spring or a database. */
public final class ClientLinkRules {

    private ClientLinkRules() {}

    public static final int CODE_DAYS = 7;
    public static final int DEFAULT_ACCESS_DAYS = 90;
    public static final int MAX_ACCESS_DAYS = 366;
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";

    /** A one-time code of twelve characters in three groups; letters and digits that look alike are left out. */
    public static String newCode(Random random) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) sb.append('-');
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }

    public static String newCode() { return newCode(new SecureRandom()); }

    /** Upper case, no dashes or spaces, so a code typed with or without them matches. */
    public static String normalise(String code) {
        return code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase();
    }

    public static boolean looksLikeCode(String code) {
        String n = normalise(code);
        if (n.length() != 12) return false;
        for (char c : n.toCharArray()) if (ALPHABET.indexOf(c) < 0) return false;
        return true;
    }

    public static String hash(String code) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(normalise(code).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Instant codeExpiry(Instant now) { return now.plus(CODE_DAYS, ChronoUnit.DAYS); }

    /** Days of access the business grants: the default when none is given, otherwise 1 to 366. */
    public static String daysProblem(Integer days) {
        if (days == null) return null;
        if (days < 1 || days > MAX_ACCESS_DAYS) return "Access can last from 1 to " + MAX_ACCESS_DAYS + " days";
        return null;
    }

    public static Instant accessEnd(Instant now, Integer days) { return now.plus(days == null ? DEFAULT_ACCESS_DAYS : days, ChronoUnit.DAYS); }

    public static String inviteProblem(String clientStatus, boolean openLinkExists) {
        if (!"ACTIVE".equals(clientStatus)) return "Only an active client can be linked";
        if (openLinkExists) return "This client already has a link or an unused code. End or cancel it first";
        return null;
    }

    /** Why a code cannot be accepted, in words that do not say which part was wrong. */
    public static String acceptProblem(String status, Instant codeExpiresAt, Instant now, UUID firmTenant, UUID businessTenant) {
        String generic = "That code is not valid or has expired. Ask the firm for a new one";
        if (!"PENDING".equals(status) || codeExpiresAt == null || !codeExpiresAt.isAfter(now)) return generic;
        if (firmTenant != null && firmTenant.equals(businessTenant)) return "A firm cannot link to its own business";
        return null;
    }

    public static String endProblem(String status, String reason) {
        if (!"ACTIVE".equals(status)) return "Only an active link can be ended";
        if (reason == null || reason.isBlank()) return "Give a reason for ending the link";
        if (reason.length() > 2000) return "The reason is too long (2 000 characters at most)";
        return null;
    }

    public static String cancelProblem(String status) {
        return "PENDING".equals(status) ? null : "Only an unused code can be cancelled";
    }

    /** A link that is active but past its access date no longer counts. */
    public static String effective(String status, Instant expiresAt, Instant now) {
        if ("ACTIVE".equals(status) && expiresAt != null && !expiresAt.isAfter(now)) return "EXPIRED";
        return status;
    }

    /** Why a business cannot start a link: the period, the note, and one unused code at a time. */
    public static String businessInviteProblem(Integer days, String scopeNote, boolean unusedCodeExists) {
        String d = daysProblem(days);
        if (d != null) return d;
        if (scopeNote != null && scopeNote.length() > 2000) return "The scope note is too long (2 000 characters at most)";
        if (unusedCodeExists) return "You already have a code that has not been used. Cancel it before making another";
        return null;
    }

    /** Why a firm cannot use a business's code on this client. The code problems say nothing about which part was wrong. */
    public static String redeemProblem(String inviteStatus, Instant codeExpiresAt, Instant now, UUID firmTenant, UUID businessTenant, String clientStatus, boolean openLinkExists) {
        String code = acceptProblem(inviteStatus, codeExpiresAt, now, firmTenant, businessTenant);
        if (code != null) return code;
        return inviteProblem(clientStatus, openLinkExists);
    }
}
