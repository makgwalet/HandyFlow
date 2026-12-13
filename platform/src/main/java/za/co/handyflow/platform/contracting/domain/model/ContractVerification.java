package za.co.handyflow.platform.contracting.domain.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;

/**
 * The verification code printed on a contract's certificate of completion. Stored without dashes (16 upper-case hex
 * characters); shown as four groups of four. Migration V1103 computes the same value in SQL for contracts sent before it.
 */
public final class ContractVerification {

    private ContractVerification() {}

    /** First 16 hex characters of SHA-256(id + ":" + bodyHash), upper case. */
    public static String codeFor(UUID contractId, String bodyHash) {
        if (contractId == null || bodyHash == null || bodyHash.isBlank())
            throw new IllegalArgumentException("A verification code needs the contract id and its locked text fingerprint");
        try {
            byte[] d = MessageDigest.getInstance("SHA-256")
                    .digest((contractId + ":" + bodyHash).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d).substring(0, 16).toUpperCase(Locale.ROOT);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "3F9A2C1E77B04D1E" -> "3F9A-2C1E-77B0-4D1E". */
    public static String display(String code) {
        if (code == null || code.length() != 16) return code;
        return code.substring(0, 4) + "-" + code.substring(4, 8) + "-" + code.substring(8, 12) + "-" + code.substring(12);
    }

    /** What a person typed, made comparable: dashes, spaces and case ignored. Null when it cannot be a code. */
    public static String normalise(String typed) {
        if (typed == null) return null;
        String t = typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        return t.matches("^[0-9A-F]{16}$") ? t : null;
    }
}
