package za.co.handyflow.platform.shared.email;

import java.util.Base64;
import java.util.Set;

/** A tenant logo kept as a {@code data:} URI, unpacked so it can travel as an inline image on an email. */
public record InlineLogo(byte[] bytes, String contentType) {

    private static final Set<String> TYPES = Set.of("image/png", "image/jpeg", "image/gif");
    private static final int MAX_BYTES = 300_000;   // big inline images are what spam filters dislike

    /** Null unless the value is a small PNG, JPEG or GIF data URI. SVG is never sent: mail clients block or mangle it. */
    public static InlineLogo parse(String dataUri) {
        if (dataUri == null || !dataUri.startsWith("data:")) return null;
        int comma = dataUri.indexOf(',');
        if (comma < 0) return null;
        String head = dataUri.substring(5, comma).toLowerCase();
        if (!head.endsWith(";base64")) return null;
        String type = head.substring(0, head.length() - 7);
        if (!TYPES.contains(type)) return null;
        try {
            byte[] b = Base64.getMimeDecoder().decode(dataUri.substring(comma + 1));
            return b.length == 0 || b.length > MAX_BYTES ? null : new InlineLogo(b, type);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
