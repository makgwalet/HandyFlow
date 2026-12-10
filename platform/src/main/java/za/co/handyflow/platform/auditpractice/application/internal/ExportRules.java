package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.OffsetDateTime;
import java.util.List;

/** Rules for the engagement file export: safe file names and the index that lists what is in the zip. */
public final class ExportRules {
    private ExportRules() {}

    public record Item(String path, String description) {}

    /** A name that is safe inside a zip: letters, digits, dot, dash and underscore only, never empty, never a path. */
    public static String safeName(String raw) {
        if (raw == null) return "item";
        String s = raw.trim().replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[.-]+", "");
        if (s.length() > 80) s = s.substring(0, 80);
        return s.isEmpty() ? "item" : s;
    }

    /** The index.txt placed first in the zip. It states what the export is and what it is not. */
    public static String index(String engagementReference, String engagementName, OffsetDateTime exportedAt, String exportedBy, List<Item> items) {
        StringBuilder b = new StringBuilder();
        b.append("Engagement file export\n");
        b.append("Engagement: ").append(engagementReference).append(" - ").append(engagementName).append('\n');
        b.append("Exported: ").append(exportedAt).append(" by user ").append(exportedBy).append('\n');
        b.append("\nThis is a copy of the records held in HandyFlow at the time of the export, one JSON file per record type.\n");
        b.append("It does not include files stored outside HandyFlow; an evidence reference is a note, not an attached file.\n");
        b.append("The export is logged in the engagement's access log. This index is not a statement that the file is complete or assembled.\n");
        b.append("\nContents (").append(items.size()).append(" files):\n");
        for (Item i : items) b.append("  ").append(i.path()).append(" - ").append(i.description()).append('\n');
        return b.toString();
    }
}
