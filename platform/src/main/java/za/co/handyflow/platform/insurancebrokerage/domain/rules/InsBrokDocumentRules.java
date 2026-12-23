package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import java.util.List;

/** Rules for files kept against a policy. */
public final class InsBrokDocumentRules {
    private InsBrokDocumentRules() {}

    public static final List<String> DOC_TYPES = List.of("SCHEDULE", "CERTIFICATE", "INVOICE", "ENDORSEMENT", "VALUATION", "OTHER");
    public static final long MAX_FILE_BYTES = 15L * 1024 * 1024;

    /** A file name with path pieces and control characters taken out, never empty, at most 200 characters. */
    public static String safeName(String original) {
        String n = original == null ? "" : original.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}<>:\"|?*]", "_").trim();
        if (n.isEmpty() || n.equals(".") || n.equals("..")) n = "document";
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    /** The first problem with a file about to be kept, or null. The name is shown to clients and kept in storage, so it must hold no identity number. */
    public static String problem(String docType, String fileName, long size) {
        if (docType == null || !DOC_TYPES.contains(docType)) return "Document type must be one of " + String.join(", ", DOC_TYPES);
        if (size <= 0) return "Choose a file to upload";
        if (size > MAX_FILE_BYTES) return "The file is larger than 15 MB";
        if (InsBrokRules.looksLikeIdNumber(fileName)) return "Rename the file first: its name must not contain an identity number";
        return null;
    }
}
