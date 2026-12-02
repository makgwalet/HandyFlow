package za.co.handyflow.platform.creative.application.internal;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Rules for the asset library: kinds, tags and search. Pure. */
public final class CreAssetRules {

    private CreAssetRules() {}

    public static final int MAX_TAGS = 10;
    public static final int MAX_TAG_LENGTH = 30;

    private static final Set<String> IMAGE = Set.of("png", "jpg", "jpeg", "gif", "webp");
    private static final Set<String> VIDEO = Set.of("mp4", "m4v", "mov", "webm");

    /** IMAGE, VIDEO or DOCUMENT from the extension; null for anything else (those are refused by the file rules anyway). */
    public static String kind(String fileName) {
        if (fileName == null) return null;
        int dot = fileName.lastIndexOf('.');
        if (dot < 0 || dot == fileName.length() - 1) return null;
        String ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (IMAGE.contains(ext)) return "IMAGE";
        if (VIDEO.contains(ext)) return "VIDEO";
        if ("pdf".equals(ext)) return "DOCUMENT";
        return null;
    }

    /** A new version must be the same kind of file as the asset, so an asset stays one thing. */
    public static boolean sameKind(String assetKind, String fileName) {
        return assetKind != null && assetKind.equals(kind(fileName));
    }

    /** Lower-case, spaces become dashes, empties and repeats dropped. Returns the clean list, or null when there are too many or one is invalid. */
    public static List<String> normaliseTags(List<String> raw) {
        if (raw == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (String t : raw) {
            if (t == null) continue;
            String clean = t.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
            if (clean.isEmpty()) continue;
            if (clean.length() > MAX_TAG_LENGTH || !clean.matches("[a-z0-9_-]+")) return null;
            out.add(clean);
        }
        return out.size() > MAX_TAGS ? null : new ArrayList<>(out);
    }

    public static String joinTags(List<String> tags) {
        return tags == null || tags.isEmpty() ? null : String.join(",", tags);
    }

    public static List<String> splitTags(String stored) {
        return stored == null || stored.isBlank() ? List.of() : List.of(stored.split(","));
    }

    /** Free-text search over name, description and tags; blank matches everything. */
    public static boolean matches(String q, String name, String description, String tags) {
        if (q == null || q.isBlank()) return true;
        String needle = q.trim().toLowerCase(Locale.ROOT);
        return contains(name, needle) || contains(description, needle) || contains(tags, needle);
    }

    private static boolean contains(String s, String needle) {
        return s != null && s.toLowerCase(Locale.ROOT).contains(needle);
    }
}
