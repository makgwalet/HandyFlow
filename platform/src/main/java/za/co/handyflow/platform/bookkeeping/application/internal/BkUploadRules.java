package za.co.handyflow.platform.bookkeeping.application.internal;

import za.co.handyflow.platform.shared.FileSignatureRules;

/**
 * What a client may send in answer to a request. Pure. A file is accepted only while the request is open, up to a small number per request and a size
 * limit, and only if its first bytes agree with its name (PDF, image, Word or Excel). This is a sanity check, not a virus scan.
 */
public final class BkUploadRules {
    private BkUploadRules() {}

    public static final long MAX_BYTES = 10L * 1024 * 1024;
    public static final int MAX_FILES = 5;
    public static final int MAX_NAME = 120;

    /** Null when the file may be added; otherwise what is wrong, in words for the client. */
    public static String problem(String requestStatus, int filesAlready, String fileName, long size, byte[] head) {
        if (!"OPEN".equals(requestStatus)) return "This request is no longer open, so no more files can be added.";
        if (filesAlready >= MAX_FILES) return "A request can have up to " + MAX_FILES + " files. Send the rest by another route, or combine them into one PDF.";
        if (size <= 0) return "That file is empty.";
        if (size > MAX_BYTES) return "That file is larger than " + (MAX_BYTES / (1024 * 1024)) + " MB. Make it smaller, or split it, and try again.";
        return FileSignatureRules.problem(fileName, head, FileSignatureRules.DOCUMENT_TYPES);
    }

    /** Null when a sent file may be taken back: only while the request is still open (after that the practice may already be relying on it). */
    public static String removeProblem(String requestStatus) {
        return "OPEN".equals(requestStatus) ? null : "This request is no longer open, so the files sent for it can no longer be removed. Please contact your bookkeeper.";
    }

    /** The name as kept: no folders, no control characters, and not so long it fills a row. */
    public static String safeName(String raw) {
        String s = raw == null ? "" : raw;
        int slash = Math.max(s.lastIndexOf('/'), s.lastIndexOf('\\'));
        if (slash >= 0) s = s.substring(slash + 1);
        StringBuilder out = new StringBuilder();
        for (char c : s.toCharArray()) if (c >= 0x20 && c != 0x7F) out.append(c);
        String t = out.toString().trim();
        if (t.isEmpty()) return "file";
        if (t.length() > MAX_NAME) {
            int dot = t.lastIndexOf('.');
            String ext = dot > 0 && t.length() - dot <= 8 ? t.substring(dot) : "";
            t = t.substring(0, MAX_NAME - ext.length()) + ext;
        }
        return t;
    }
}
