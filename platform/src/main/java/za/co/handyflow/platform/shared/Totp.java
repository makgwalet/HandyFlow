package za.co.handyflow.platform.shared;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;

/** Six-digit time-based codes (RFC 6238: HMAC-SHA1, 30-second steps), as authenticator apps make them. Pure. Used for HandyFlow staff and for customers. */
public final class Totp {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private Totp() {}

    public static String newSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return encode(bytes);
    }

    /** True for the code of this moment, or of the step before or after it (clock drift). */
    public static boolean matches(String secret, String code, Instant now) { return step(secret, code, now) >= 0; }

    /** Which 30-second step the code belongs to, or -1 when it does not match. Keep the last one that was accepted and refuse it and older ones, so that a code works once. */
    public static long step(String secret, String code, Instant now) {
        if (secret == null || secret.isBlank() || code == null) return -1;
        byte[] given = code.trim().getBytes(StandardCharsets.UTF_8);
        long found = -1;
        for (int i = -1; i <= 1; i++) {
            Instant at = now.plusSeconds(30L * i);
            if (MessageDigest.isEqual(code(secret, at).getBytes(StandardCharsets.UTF_8), given)) found = Math.floorDiv(at.getEpochSecond(), 30L);
        }
        return found;
    }

    /** What the QR code holds. */
    public static String uri(String issuer, String account, String secret) {
        java.util.function.UnaryOperator<String> enc = v -> java.net.URLEncoder.encode(v, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + enc.apply(issuer) + ":" + enc.apply(account) + "?secret=" + secret + "&issuer=" + enc.apply(issuer);
    }

    public static String code(String secret, Instant at) {
        long step = Math.floorDiv(at.getEpochSecond(), 30L);
        byte[] data = new byte[8];
        for (int i = 7; i >= 0; i--) {
            data[i] = (byte) (step & 0xFF);
            step >>= 8;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(decode(secret), "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0xF;
            int otp = ((hash[offset] & 0x7F) << 24) | ((hash[offset + 1] & 0xFF) << 16) | ((hash[offset + 2] & 0xFF) << 8) | (hash[offset + 3] & 0xFF);
            return String.format("%06d", otp % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("This server cannot calculate two-factor codes", e);
        }
    }

    public static String encode(byte[] data) {
        StringBuilder sb = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                sb.append(BASE32.charAt((buffer >> bits) & 0x1F));
            }
        }
        if (bits > 0) sb.append(BASE32.charAt((buffer << (5 - bits)) & 0x1F));
        return sb.toString();
    }

    static byte[] decode(String s) {
        String clean = s.toUpperCase().replace("=", "");
        byte[] out = new byte[clean.length() * 5 / 8];
        int buffer = 0, bits = 0, index = 0;
        for (char c : clean.toCharArray()) {
            int val = BASE32.indexOf(c);
            if (val < 0) continue;
            buffer = (buffer << 5) | val;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out[index++] = (byte) (buffer >> bits);
            }
        }
        return out;
    }
}
