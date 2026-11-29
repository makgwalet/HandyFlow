package za.co.handyflow.platform.accounting.domain.rules;

import java.util.Set;

/** What may be attached to a journal entry, and when an attachment may be taken off. */
public final class JournalAttachmentRules {
    private JournalAttachmentRules() {}

    public static final long MAX_BYTES = 5L * 1024 * 1024;
    public static final int MAX_PER_JOURNAL = 10;
    public static final Set<String> CONTENT_TYPES = Set.of(
            "application/pdf", "image/png", "image/jpeg", "text/csv",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    /** The reason a file cannot be attached, or null. */
    public static String addProblem(String name, String contentType, long size, long alreadyAttached) {
        if (name == null || name.isBlank() || name.length() > 255) return "The file needs a name of at most 255 characters.";
        if (size <= 0) return "The file is empty.";
        if (size > MAX_BYTES) return "The file is larger than 5 MB.";
        if (contentType == null || !CONTENT_TYPES.contains(contentType.toLowerCase())) return "Attach a PDF, PNG, JPEG, CSV or Excel (.xlsx) file.";
        if (alreadyAttached >= MAX_PER_JOURNAL) return "A journal can have at most " + MAX_PER_JOURNAL + " attachments.";
        return null;
    }

    /** The reason an attachment cannot be removed, or null. Once a journal is posted its documents are part of the record. */
    public static String removeProblem(String journalStatus) {
        return "DRAFT".equals(journalStatus) ? null : "Attachments on a posted journal are part of the record and cannot be removed.";
    }

    /** A file name safe to put in a header and a path: no separators, quotes or line breaks. */
    public static String cleanName(String name) {
        return name == null ? null : name.replaceAll("[\\\\/\\r\\n\"]", "_");
    }
}
