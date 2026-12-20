package za.co.handyflow.platform.property.domain.model;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/** The pure rules of lease signing (PR-16): tokens, one-time codes, drawn signatures, hashes and who signs next. */
public final class LeaseSigningRules {
    private LeaseSigningRules() {}

    public static final int OTP_MAX_ATTEMPTS = 5;
    public static final int OTP_MAX_SENDS = 5;
    public static final int OTP_MINUTES = 10;
    public static final int LINK_DAYS = 7;
    public static final int MAX_SIGNATURE_BYTES = 300_000;

    private static final SecureRandom RANDOM = new SecureRandom();

    public static String sha256(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    public static String sha256(String s) { return sha256(s.getBytes(StandardCharsets.UTF_8)); }

    /** A new link token: 32 random bytes. Only its hash is stored. */
    public static String newToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
    public static String tokenHash(String token) { return sha256("lease-sign-token:" + token); }

    public static String newOtp() { return String.format("%06d", RANDOM.nextInt(1_000_000)); }
    /** The code is bound to the signer and a server secret, so a stolen hash cannot be tried offline for another signer. */
    public static String otpHash(String otp, String signerId, String pepper) { return sha256("lease-sign-otp:" + pepper + ":" + signerId + ":" + otp); }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    /** Null when the code may be tried, otherwise the problem in plain words. */
    public static String otpProblem(String storedHash, Instant expiresAt, int attempts, Instant now) {
        if (storedHash == null || expiresAt == null) return "Ask for a new code first.";
        if (attempts >= OTP_MAX_ATTEMPTS) return "Too many wrong codes. Ask for a new code.";
        if (now.isAfter(expiresAt)) return "That code has expired. Ask for a new code.";
        return null;
    }

    public static String linkProblem(String status, Instant tokenExpires, Instant now) {
        if ("SIGNED".equals(status)) return "This lease has already been signed by you.";
        if (tokenExpires == null || !"INVITED".equals(status)) return "This signing link is no longer valid. Ask for a new one.";
        if (now.isAfter(tokenExpires)) return "This signing link has expired. Ask for a new one.";
        return null;
    }

    /** Null when the image is a real drawn signature: a PNG of sensible size with ink on it. */
    public static String signatureProblem(byte[] png) {
        if (png == null || png.length < 200) return "Draw your signature in the box.";
        if (png.length > MAX_SIGNATURE_BYTES) return "That signature image is too large.";
        byte[] magic = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int i = 0; i < magic.length; i++) if (png[i] != magic[i]) return "The signature must be a PNG image.";
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
            if (img == null) return "The signature image could not be read.";
            int w = img.getWidth(), h = img.getHeight();
            if (w < 100 || h < 40 || w > 2000 || h > 1000) return "The signature image is the wrong size.";
            long ink = 0;
            for (int y = 0; y < h; y += 2) for (int x = 0; x < w; x += 2) {
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
                if (a > 40 && (r + g + b) / 3 < 160) ink++;
            }
            long sampled = (long) ((w + 1) / 2) * ((h + 1) / 2);
            if (ink * 1000 < sampled * 2) return "Draw your signature in the box.";   // under 0.2% of the box has ink
        } catch (Exception e) { return "The signature image could not be read."; }
        return null;
    }

    /** The decoded bytes of a "data:image/png;base64,..." string, or null when it is not one. */
    public static byte[] decodePngDataUrl(String dataUrl) {
        if (dataUrl == null) return null;
        String p = "data:image/png;base64,";
        if (!dataUrl.startsWith(p) || dataUrl.length() > MAX_SIGNATURE_BYTES * 2) return null;
        try { return Base64.getDecoder().decode(dataUrl.substring(p.length())); } catch (IllegalArgumentException e) { return null; }
    }

    /** The landlord signs first, then the tenant. Null when everyone has signed. Each entry is "ROLE:STATUS" in signing order. */
    public static String nextSigner(List<String[]> roleAndStatus) {
        for (String[] rs : roleAndStatus) if (!"SIGNED".equals(rs[1])) return rs[0];
        return null;
    }

    /** What a signed document says about who signed, for the signature block and the footer. */
    public static String evidenceLine(String name, Instant at, String ip, String sigHash) {
        return "Signed electronically by " + name + " on " + at + " from " + (ip == null ? "unknown address" : ip)
                + " (one-time code and drawn signature; signature fingerprint " + (sigHash == null ? "" : sigHash.substring(0, 12)) + ")";
    }

    /** The text that is signed, fixed in a form that gives the same hash for the same content. */
    public static String canonical(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) b.append(p == null ? "" : p.strip()).append('\u001f');
        return b.toString();
    }
}
