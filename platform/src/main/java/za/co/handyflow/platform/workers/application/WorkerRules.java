package za.co.handyflow.platform.workers.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** The numbers and formats of worker sign-in. Pure. */
public final class WorkerRules {

    private WorkerRules() {}

    public static final Duration CODE_LIFE = Duration.ofMinutes(15), PIN_LOCK = Duration.ofMinutes(15), SESSION_LIFE = Duration.ofDays(30), CLOCK_SKEW = Duration.ofMinutes(10), FUTURE_SKEW = Duration.ofMinutes(5);
    /** After the last day, work captured before it may still be sent. */
    public static final Duration AFTER_END = Duration.ofDays(7);
    public static final int PIN_TRIES = 5, MOST_OFFLINE_HOURS = 72, MOST_ITEMS = 100;

    /** Without letters and digits that look alike. 32^8 codes that live 15 minutes, five tries for each address. */
    private static final String LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final Set<String> COMMON = Set.of("112233", "696969", "159753", "123321", "010203", "147258", "789456");

    /** Never captured without signal: 23 December decisions. The word is looked for in the name of the type, so nobody adds one by accident. */
    private static final Pattern NEVER_OFFLINE = Pattern.compile("(^|_)(PAY|PAYMENT|PAYOUT|REFUND|SETTLE|SETTLEMENT|APPROVE|APPROVAL|RELEASE|POST|POSTING|JOURNAL|LEDGER|ROLE|PERMISSION|GRANT|ACCESS)(_|$)");

    public static boolean neverOffline(String type) { return NEVER_OFFLINE.matcher(type).find(); }

    public static boolean weakPin(String pin) {
        if (pin == null || !pin.matches("[0-9]{6}") || COMMON.contains(pin)) return true;
        boolean same = true, up = true, down = true;
        for (int i = 1; i < 6; i++) {
            int d = pin.charAt(i) - pin.charAt(i - 1);
            same &= d == 0; up &= d == 1; down &= d == -1;
        }
        return same || up || down || pin.startsWith(pin.substring(3)) || pin.startsWith(pin.substring(2));   // 123123 and 121212
    }

    public static String newPin(SecureRandom random) {
        for (;;) { String pin = String.format("%06d", random.nextInt(1_000_000)); if (!weakPin(pin)) return pin; }
    }

    public static String newCode(SecureRandom random) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        return b.toString();
    }

    /** As typed: spaces, dashes and small letters do not matter. */
    public static String plainCode(String typed) { return typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""); }

    public static String newToken(SecureRandom random) { byte[] b = new byte[32]; random.nextBytes(b); return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    public static String sha256(String s) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }

    /** Digits with the country code, so that 082 123 4567 and +27 82 123 4567 are one number. Null when there is no number. */
    public static String phone(String typed) {
        String d = typed == null ? "" : typed.replaceAll("[^0-9]", "");
        if (d.startsWith("00")) d = d.substring(2);
        else if (d.startsWith("0") && d.length() == 10) d = "27" + d.substring(1);
        return d.length() < 9 || d.length() > 15 ? null : d;
    }

    // ── The key of the phone ────────────────────────────────────────────────────────────────────────────────────────

    /** What comes before 32 raw bytes to make an X.509 key of the kind Ed25519. */
    private static final byte[] X509_ED25519 = HexFormat.of().parseHex("302a300506032b6570032100");

    /** Null when it is not a key. */
    static PublicKey key(String base64url) {
        try {
            byte[] raw = Base64.getUrlDecoder().decode(base64url);
            if (raw.length != 32) return null;
            byte[] all = java.util.Arrays.copyOf(X509_ED25519, 44);
            System.arraycopy(raw, 0, all, 12, 32);
            return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(all));
        } catch (GeneralSecurityException | IllegalArgumentException e) { return null; }
    }

    /** What the phone signs: the parts, one on each line, starting with what it is for. */
    public static String signed(String purpose, String device, long at, String... parts) { return "HF1\n" + purpose + "\n" + device + "\n" + at + "\n" + String.join("\n", parts); }

    static boolean signedBy(String publicKey, String text, String signature) {
        PublicKey key = key(publicKey);
        if (key == null || signature == null) return false;
        try {
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(key);
            s.update(text.getBytes(StandardCharsets.UTF_8));
            return s.verify(Base64.getUrlDecoder().decode(signature));
        } catch (GeneralSecurityException | IllegalArgumentException e) { return false; }
    }
}
