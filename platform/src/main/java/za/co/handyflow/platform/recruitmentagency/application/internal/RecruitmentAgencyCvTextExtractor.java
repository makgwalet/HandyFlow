package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/** Pulls plain text out of a CV file. PDF and Word (.docx and the older .doc); anything else, or an unreadable or scanned file (no text to read), gives null. */
@Component
public class RecruitmentAgencyCvTextExtractor {

    static final int MAX_PAGES = 15;
    static final int MAX_CHARS = 60_000;

    /** The text, or null when the file is not a readable PDF or .docx or has no text in it (a scan, say). */
    public String extract(byte[] content, String fileName, String contentType) {
        if (content == null || content.length == 0) return null;
        String name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        try {
            String text = null;
            if (name.endsWith(".pdf") || type.contains("pdf") || isPdf(content)) text = pdf(content);
            else if (name.endsWith(".docx") || type.contains("wordprocessingml") || isZip(content)) text = docx(content);
            else if (name.endsWith(".doc") || type.contains("msword") || isOle(content)) text = doc(content);
            if (text == null || text.isBlank()) return null;
            return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
        } catch (Exception e) {
            return null; // damaged, encrypted or an odd format: the caller tells the person to type the details
        }
    }

    private static boolean isPdf(byte[] c) {
        return c.length > 4 && c[0] == '%' && c[1] == 'P' && c[2] == 'D' && c[3] == 'F';
    }

    private static boolean isZip(byte[] c) {
        return c.length > 4 && c[0] == 'P' && c[1] == 'K';
    }

    private static boolean isOle(byte[] c) {
        return c.length > 8 && (c[0] & 0xFF) == 0xD0 && (c[1] & 0xFF) == 0xCF && (c[2] & 0xFF) == 0x11 && (c[3] & 0xFF) == 0xE0;
    }

    private static String doc(byte[] content) throws Exception {
        try (var d = new org.apache.poi.hwpf.HWPFDocument(new ByteArrayInputStream(content)); var ex = new org.apache.poi.hwpf.extractor.WordExtractor(d)) {
            return ex.getText();
        }
    }

    private static String pdf(byte[] content) throws Exception {
        try (var doc = Loader.loadPDF(content)) {
            if (doc.isEncrypted()) return null;
            var stripper = new PDFTextStripper();
            stripper.setEndPage(MAX_PAGES);
            return stripper.getText(doc);
        }
    }

    private static String docx(byte[] content) throws Exception {
        try (var doc = new XWPFDocument(new ByteArrayInputStream(content)); var ex = new XWPFWordExtractor(doc)) {
            return ex.getText();
        }
    }
}
