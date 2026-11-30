package za.co.handyflow.platform.invoicing.application.internal;

import java.util.Locale;
import java.util.Set;

/** Files attached to a quote or invoice: what is allowed. Pure. */
public final class AttachmentRules {

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final int MAX_PER_DOCUMENT = 10;
    private static final Set<String> EXTENSIONS = Set.of("pdf", "png", "jpg", "jpeg", "doc", "docx", "xls", "xlsx", "csv", "txt");

    private AttachmentRules() {}

    /** The name without any folder part, and without characters that do not belong in a file name. */
    public static String cleanName(String name) {
        if (name == null) return "";
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"<>|:*?]", "_").trim();
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    public static String extension(String name) {
        int i = name == null ? -1 : name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** Null when the file may be attached. */
    public static String problem(String fileName, long size, int alreadyAttached) {
        String n = cleanName(fileName);
        if (n.isEmpty()) return "The file has no name.";
        if (size <= 0) return "The file is empty.";
        if (size > MAX_BYTES) return "A file can be at most 10 MB.";
        if (!EXTENSIONS.contains(extension(n))) return "Attach a PDF, image (PNG or JPG), Word, Excel, CSV or text file.";
        if (alreadyAttached >= MAX_PER_DOCUMENT) return "A document can have at most " + MAX_PER_DOCUMENT + " attachments.";
        return null;
    }
}
