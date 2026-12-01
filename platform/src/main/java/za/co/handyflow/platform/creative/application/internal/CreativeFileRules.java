package za.co.handyflow.platform.creative.application.internal;

import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.FileSignatureRules.Detected;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

/**
 * What a Creative proof or deliverable file may be. Pure, no I/O.
 * <p>
 * The rules are about the bytes, not what the sender says: the content type is worked out from the file extension (never taken from the request),
 * and the opening bytes must match the extension. Programs are refused outright. SVG and HTML are not on the list at all, because they can carry
 * script and a proof is opened in a browser, by staff and by the client.
 * <p>
 * This is a sanity check, not a virus scan.
 */
public final class CreativeFileRules {

    private CreativeFileRules() {}

    /** 50 MB per file, measured after decoding. */
    public static final long MAX_BYTES = 50L * 1024 * 1024;
    /** 2 MB for a preview thumbnail. */
    public static final long MAX_THUMBNAIL_BYTES = 2L * 1024 * 1024;

    private static final Map<String, String> TYPE_BY_EXTENSION = Map.ofEntries(
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("pdf", "application/pdf"),
            Map.entry("mp4", "video/mp4"),
            Map.entry("m4v", "video/mp4"),
            Map.entry("mov", "video/quicktime"),
            Map.entry("webm", "video/webm"));

    public static final String ACCEPTED_LIST = ".png, .jpg, .jpeg, .gif, .webp, .pdf, .mp4, .m4v, .mov or .webm";

    /** The content type for a file name, or null when the extension is not accepted. */
    public static String contentTypeFor(String fileName) {
        return TYPE_BY_EXTENSION.get(extension(fileName));
    }

    /** The content type to serve a stored file with: the accepted one, or a download-only type for anything older that is not on the list. */
    public static String safeContentType(String fileName) {
        String t = contentTypeFor(fileName);
        return t != null ? t : "application/octet-stream";
    }

    /** Whether a browser may show the file in place. Anything else is served as a download. */
    public static boolean inlineAllowed(String fileName) {
        return contentTypeFor(fileName) != null;
    }

    /** Decodes base64, tolerating a {@code data:...;base64,} prefix and line breaks. Returns null when it is not valid base64. */
    public static byte[] decode(String base64) {
        if (base64 == null) return null;
        String s = base64.trim();
        int comma = s.indexOf(',');
        if (s.startsWith("data:") && comma > 0) s = s.substring(comma + 1);
        try {
            return Base64.getMimeDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** What is wrong with the file, in words for the person uploading it; null when it is acceptable. */
    public static String problem(String fileName, byte[] content) {
        if (content == null) return "The file could not be read. Try uploading it again.";
        if (content.length == 0) return "The file is empty.";
        if (content.length > MAX_BYTES) return "The file is larger than " + (MAX_BYTES / (1024 * 1024)) + " MB.";
        String ext = extension(fileName);
        if (!TYPE_BY_EXTENSION.containsKey(ext)) return "The file name must end in " + ACCEPTED_LIST + ".";

        byte[] head = java.util.Arrays.copyOf(content, Math.min(content.length, FileSignatureRules.HEAD_BYTES));
        Detected actual = FileSignatureRules.detect(head);
        if (actual == Detected.PROGRAM) return "This file is a program, not a design file, and cannot be uploaded.";

        boolean matches = switch (ext) {
            case "png" -> actual == Detected.PNG;
            case "jpg", "jpeg" -> actual == Detected.JPEG;
            case "pdf" -> actual == Detected.PDF;
            case "gif" -> startsWithAscii(head, 0, "GIF87a") || startsWithAscii(head, 0, "GIF89a");
            case "webp" -> startsWithAscii(head, 0, "RIFF") && startsWithAscii(head, 8, "WEBP");
            case "mp4", "m4v", "mov" -> startsWithAscii(head, 4, "ftyp") || startsWithAscii(head, 4, "moov")
                    || startsWithAscii(head, 4, "mdat") || startsWithAscii(head, 4, "wide");
            case "webm" -> head.length >= 4 && (head[0] & 0xFF) == 0x1A && (head[1] & 0xFF) == 0x45
                    && (head[2] & 0xFF) == 0xDF && (head[3] & 0xFF) == 0xA3;
            default -> false;
        };
        if (!matches) return "The file is named ." + ext + " but its contents are not a " + ext.toUpperCase(Locale.ROOT)
                + " file. Save it in the right format and try again.";
        return null;
    }

    /** A preview image: PNG or JPEG, up to 2 MB. Null when acceptable. */
    public static String thumbnailProblem(byte[] content) {
        if (content == null) return "The preview image could not be read.";
        if (content.length == 0) return "The preview image is empty.";
        if (content.length > MAX_THUMBNAIL_BYTES) return "The preview image is larger than 2 MB.";
        Detected d = FileSignatureRules.detect(java.util.Arrays.copyOf(content, Math.min(content.length, 16)));
        if (d != Detected.PNG && d != Detected.JPEG) return "The preview image must be a PNG or JPEG.";
        return null;
    }

    /** The preview's content type, from its bytes. Call only after {@link #thumbnailProblem} returned null. */
    public static String thumbnailContentType(byte[] content) {
        return FileSignatureRules.detect(java.util.Arrays.copyOf(content, Math.min(content.length, 16))) == Detected.PNG ? "image/png" : "image/jpeg";
    }

    static String extension(String fileName) {
        if (fileName == null) return "";
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }

    private static boolean startsWithAscii(byte[] b, int offset, String s) {
        byte[] want = s.getBytes(StandardCharsets.US_ASCII);
        if (b.length < offset + want.length) return false;
        for (int i = 0; i < want.length; i++) if (b[offset + i] != want[i]) return false;
        return true;
    }
}
