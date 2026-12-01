package za.co.handyflow.platform.compliancetender.application.internal;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Checks that an uploaded file really is what its name says, by reading its first bytes. A name and a content type are whatever the sender typed; the
 * opening bytes are what the file is. Pure, no I/O: the caller reads {@link #HEAD_BYTES} bytes and passes them in.
 * <p>
 * This is a sanity check, not a malware scan: it stops a renamed program or a wrong file type being stored as a company's tax clearance or a tender receipt,
 * but a well-formed file carrying hostile content passes. A virus scan is a separate control (audit gap, still open).
 */
public final class FileSignatureRules {

    private FileSignatureRules() {}

    /** How much of the file to read. A PDF may begin with a few bytes of junk before its marker, so look a little way in. */
    public static final int HEAD_BYTES = 1024;

    public enum Detected { PDF, PNG, JPEG, OOXML, OLE, PROGRAM, UNKNOWN }

    /** Compliance documents: PDF, images, Word and Excel. */
    public static final Set<Detected> DOCUMENT_TYPES = Set.of(Detected.PDF, Detected.PNG, Detected.JPEG, Detected.OOXML, Detected.OLE);
    /** Receipts: PDF, PNG, JPEG only. */
    public static final Set<Detected> RECEIPT_TYPES = Set.of(Detected.PDF, Detected.PNG, Detected.JPEG);

    public static Detected detect(byte[] head) {
        if (head == null || head.length < 4) return Detected.UNKNOWN;
        if (startsWith(head, 0x4D, 0x5A)) return Detected.PROGRAM;                       // MZ: Windows program or DLL
        if (startsWith(head, 0x7F, 'E', 'L', 'F')) return Detected.PROGRAM;               // Linux program
        if (startsWith(head, '#', '!')) return Detected.PROGRAM;                           // script with an interpreter line
        if (startsWith(head, 0xCF, 0xFA, 0xED, 0xFE) || startsWith(head, 0xCA, 0xFE, 0xBA, 0xBE)) return Detected.PROGRAM; // macOS / Java class
        if (startsWith(head, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) return Detected.PNG;
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) return Detected.JPEG;
        if (startsWith(head, 0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1)) return Detected.OLE;
        if (startsWith(head, 'P', 'K', 0x03, 0x04)) return Detected.OOXML;                // a zip; docx and xlsx are zips
        String text = new String(head, 0, Math.min(head.length, HEAD_BYTES), StandardCharsets.ISO_8859_1);
        if (text.contains("%PDF-")) return Detected.PDF;
        return Detected.UNKNOWN;
    }

    /** What the file's name promises, or null when the extension is not one this module accepts. */
    static Detected expectedFor(String fileName) {
        int dot = fileName == null ? -1 : fileName.lastIndexOf('.');
        String ext = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        return switch (ext) {
            case "pdf" -> Detected.PDF;
            case "png" -> Detected.PNG;
            case "jpg", "jpeg" -> Detected.JPEG;
            case "docx", "xlsx" -> Detected.OOXML;
            case "doc", "xls" -> Detected.OLE;
            default -> null;
        };
    }

    private static String describe(Detected d) {
        return switch (d) {
            case PDF -> "a PDF";
            case PNG -> "a PNG image";
            case JPEG -> "a JPEG image";
            case OOXML -> "a Word or Excel (.docx/.xlsx) file";
            case OLE -> "an older Word or Excel (.doc/.xls) file";
            case PROGRAM -> "a program";
            case UNKNOWN -> "something that is not a recognised document";
        };
    }

    /** What is wrong with the file, in words for the person uploading it; null when it is acceptable. */
    public static String problem(String fileName, byte[] head, Set<Detected> allowed) {
        Detected actual = detect(head);
        if (actual == Detected.PROGRAM) return "This file is a program, not a document, and cannot be uploaded.";
        if (actual == Detected.UNKNOWN) return "This file is not a recognised document. Upload a PDF, image, Word or Excel file.";
        if (!allowed.contains(actual)) return "This file is " + describe(actual) + ", which is not accepted here.";
        Detected expected = expectedFor(fileName);
        if (expected == null) return "The file name must end in .pdf, .png, .jpg, .jpeg, .doc, .docx, .xls or .xlsx.";
        if (expected != actual) return "The file is named like " + describe(expected) + " but its contents are " + describe(actual) + ". Save it in the right format and try again.";
        return null;
    }

    private static boolean startsWith(byte[] b, int... sig) {
        if (b.length < sig.length) return false;
        for (int i = 0; i < sig.length; i++) if ((b[i] & 0xFF) != sig[i]) return false;
        return true;
    }
}
