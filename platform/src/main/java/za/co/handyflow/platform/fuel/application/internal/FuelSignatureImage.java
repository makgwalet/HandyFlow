package za.co.handyflow.platform.fuel.application.internal;

import java.util.Base64;

/**
 * Turns stored signature bytes into a data URI the receipt template can print, only when the bytes really are a PNG or JPEG of a sensible size.
 * Anything else (a WebP, which the PDF engine cannot draw; a corrupt or oversized file) gives null, and the receipt says the signature is on
 * file instead of drawing nothing. Never reads a URL.
 */
final class FuelSignatureImage {
    private FuelSignatureImage() {}

    static final int MAX_BYTES = 1_000_000;

    static String dataUri(byte[] b) {
        if (b == null || b.length < 8 || b.length > MAX_BYTES) return null;
        String mime;
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') mime = "image/png";
        else if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) mime = "image/jpeg";
        else return null;
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(b);
    }
}
