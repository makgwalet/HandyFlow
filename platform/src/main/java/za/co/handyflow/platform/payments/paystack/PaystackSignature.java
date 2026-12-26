package za.co.handyflow.platform.payments.paystack;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Paystack-Signature: {@code t=<unix seconds>,v1=<key id>:<hex>}, where hex is HMAC-SHA512 over {@code t + "." + raw body} with the whole webhook signing
 * secret. There can be more than one v1 while a secret is replaced. The older X-Paystack-Signature has no time and is not accepted.
 */
final class PaystackSignature {

    static final String HEADER = "Paystack-Signature";
    static final long TOLERANCE_SECONDS = 300;

    private PaystackSignature() {}

    /** Null when genuine, otherwise why not (for our log only). */
    static String problem(String header, byte[] body, List<String> secrets, long now) {
        if (header == null || header.length() > 2000) return "no signature";
        String time = null;
        List<String> given = new ArrayList<>();
        for (String part : header.split(",")) {
            int i = part.indexOf('=');
            if (i < 0) continue;
            String k = part.substring(0, i).strip(), v = part.substring(i + 1).strip();
            if (k.equals("t")) {
                if (time != null || !v.matches("[0-9]{1,12}")) return "bad time";
                time = v;
            } else if (k.equals("v1")) given.add(v.substring(v.indexOf(':') + 1));
        }
        if (time == null || given.isEmpty()) return "no signature";
        if (Math.abs(now - Long.parseLong(time)) > TOLERANCE_SECONDS) return "too old";
        boolean ok = false;
        for (String secret : secrets) {
            byte[] expected = sign(secret, time, body).getBytes(StandardCharsets.UTF_8);
            for (String g : given) ok |= MessageDigest.isEqual(expected, g.getBytes(StandardCharsets.UTF_8));
        }
        return ok ? null : "wrong signature";
    }

    static String sign(String secret, String time, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            mac.update((time + ".").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
}
