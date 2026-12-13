package za.co.handyflow.platform.projects.application.internal;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What may happen to a snag, and what a photo link may look like. Pure.
 * START: only an OPEN snag. RESOLVE: an OPEN or IN_PROGRESS one. REJECT ("this is not a valid snag"): an OPEN or IN_PROGRESS one.
 * RESOLVED and REJECTED are final: nothing more can be done to them.
 */
public final class SnagRules {
    private SnagRules() {}

    public static final int MAX_PHOTOS = 20;
    public static final int MAX_URL = 2000;

    private static final Map<String, Set<String>> ALLOWED_FROM = Map.of(
            "START",   Set.of("OPEN"),
            "RESOLVE", Set.of("OPEN", "IN_PROGRESS"),
            "REJECT",  Set.of("OPEN", "IN_PROGRESS"));

    /** Why the action cannot be done to a snag in this status, or null when it can. */
    public static String actionProblem(String status, String action) {
        String a = action == null ? "" : action.trim().toUpperCase(Locale.ROOT);
        Set<String> from = ALLOWED_FROM.get(a);
        if (from == null) return "Unknown snag action: " + action;
        if (!from.contains(status)) {
            return switch (a) {
                case "START" -> "Work can only be started on an open snag. This one is " + pretty(status) + ".";
                default -> "This snag is already " + pretty(status) + ".";
            };
        }
        return null;
    }

    /** Why a photo link cannot be added, or null. Only https links or paths on this site; never javascript:, data: or other schemes. */
    public static String photoProblem(String url, int existing) {
        if (url == null || url.isBlank()) return "A photo link is required.";
        String u = url.trim();
        if (u.length() > MAX_URL) return "That photo link is too long.";
        boolean https = u.regionMatches(true, 0, "https://", 0, 8) && u.length() > 8;
        boolean local = u.startsWith("/") && !u.startsWith("//");
        if (!https && !local) return "A photo link must start with https:// or be a path on this site.";
        if (u.chars().anyMatch(c -> c < 0x21 || c == '<' || c == '>' || c == '"' || c == '\'')) return "That photo link has characters that are not allowed.";
        if (existing >= MAX_PHOTOS) return "A snag can hold " + MAX_PHOTOS + " photos.";
        return null;
    }

    private static String pretty(String status) { return status == null ? "in an unknown state" : status.toLowerCase(Locale.ROOT).replace('_', ' '); }

    public static final long MAX_PHOTO_BYTES = 10L * 1024 * 1024;
    private static final java.util.Set<String> IMAGE_TYPES = java.util.Set.of("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif");
    private static final java.util.Set<String> IMAGE_EXTENSIONS = java.util.Set.of("jpg", "jpeg", "png", "webp", "heic", "heif");

    /** Why an uploaded photo file cannot be added, or null. Images only, up to 10 MB, and the snag's photos (links and files together) stay within the limit. */
    public static String fileProblem(String contentType, String fileName, long size, int existing) {
        if (size <= 0) return "The photo is empty.";
        if (size > MAX_PHOTO_BYTES) return "A photo can be at most " + (MAX_PHOTO_BYTES / (1024 * 1024)) + " MB.";
        String type = contentType == null ? "" : contentType.trim().toLowerCase(java.util.Locale.ROOT);
        String name = fileName == null ? "" : fileName.trim().toLowerCase(java.util.Locale.ROOT);
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        if (!IMAGE_TYPES.contains(type) || !IMAGE_EXTENSIONS.contains(ext)) return "Only photos (JPG, PNG, WebP or HEIC) can be added.";
        if (existing >= MAX_PHOTOS) return "A snag can hold " + MAX_PHOTOS + " photos.";
        return null;
    }
}
