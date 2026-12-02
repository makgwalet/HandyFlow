package za.co.handyflow.platform.desk.domain.model;

import za.co.handyflow.platform.shared.FileSignatureRules;

import java.util.Arrays;
import java.util.Locale;

/**
 * What may be attached to a ticket. Pure rules, no I/O. A customer on the public portal is held to tighter
 * limits than staff. The type is decided from the file's opening bytes, never from the browser's claim.
 */
public final class DeskAttachmentRules {

    public static final long MAX_STAFF_BYTES = 10L * 1024 * 1024;
    public static final long MAX_CUSTOMER_BYTES = 5L * 1024 * 1024;
    public static final int MAX_PER_TICKET = 20;
    public static final int MAX_CUSTOMER_PER_TICKET = 10;
    public static final int MAX_NAME = 150;

    private DeskAttachmentRules() {}

    /** A file name safe to store and show: no folders, no control characters, no leading dots, at most 150 characters. */
    public static String safeName(String raw) {
        String n = raw == null ? "" : raw;
        int slash = Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\'));
        if (slash >= 0) n = n.substring(slash + 1);
        n = n.replaceAll("[\\p{Cntrl}\"<>:|?*]+", " ").replaceAll("\\s+", " ").strip();
        n = n.replaceAll("^[.\\s]+", "");
        if (n.isEmpty()) return "file";
        if (n.length() > MAX_NAME) {
            int dot = n.lastIndexOf('.');
            String ext = dot > 0 && n.length() - dot <= 8 ? n.substring(dot) : "";
            n = n.substring(0, MAX_NAME - ext.length()) + ext;
        }
        return n;
    }

    /** Why the file cannot be attached, in words for the person uploading it; null when it is acceptable. */
    public static String problem(String fileName, byte[] bytes, boolean customer) {
        if (bytes == null || bytes.length == 0) return "The file is empty.";
        long max = customer ? MAX_CUSTOMER_BYTES : MAX_STAFF_BYTES;
        if (bytes.length > max) return "The file is too large (maximum " + (max / (1024 * 1024)) + " MB).";
        byte[] head = Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES));
        return FileSignatureRules.problem(fileName, head, FileSignatureRules.DOCUMENT_TYPES);
    }

    /** Why one more file cannot be added to a ticket that already has these, or null. */
    public static String limitProblem(int totalOnTicket, int customerOnTicket, boolean customer) {
        if (totalOnTicket >= MAX_PER_TICKET) return "This ticket already has the maximum of " + MAX_PER_TICKET + " files.";
        if (customer && customerOnTicket >= MAX_CUSTOMER_PER_TICKET) {
            return "You have already attached the maximum of " + MAX_CUSTOMER_PER_TICKET + " files to this request.";
        }
        return null;
    }

    /** The content type to serve, from what the file really is and its extension. */
    public static String contentTypeFor(String fileName, byte[] bytes) {
        byte[] head = Arrays.copyOf(bytes, Math.min(bytes.length, FileSignatureRules.HEAD_BYTES));
        String ext = "";
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        if (dot >= 0) ext = fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return switch (FileSignatureRules.detect(head)) {
            case PDF -> "application/pdf";
            case PNG -> "image/png";
            case JPEG -> "image/jpeg";
            case OOXML -> "xlsx".equals(ext) ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case OLE -> "xls".equals(ext) ? "application/vnd.ms-excel" : "application/msword";
            default -> "application/octet-stream";
        };
    }
}
