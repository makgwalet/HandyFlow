package za.co.handyflow.platform.capture.application;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Reads the text layer of a PDF. Images and scans have none and come back empty (no OCR engine here). */
@Component
public class DocumentTextReader {

    public static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final int MAX_PAGES = 5;

    public enum Kind { PDF, IMAGE, OTHER }

    public static Kind kind(byte[] b) {
        if (b == null || b.length < 4) return Kind.OTHER;
        if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') return Kind.PDF;
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) return Kind.IMAGE;                   // JPEG
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return Kind.IMAGE; // PNG
        return Kind.OTHER;
    }

    /** Text of the first few pages, or an empty string when there is none or the file cannot be read. */
    public String read(byte[] pdf) {
        if (kind(pdf) != Kind.PDF) return "";
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            Lines lines = new Lines();
            lines.setEndPage(MAX_PAGES);
            lines.getText(doc);
            return lines.out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * The page as lines of text, top to bottom and left to right. Only text on the same baseline is one line: PDFBox's own order also joins lines
     * that merely overlap, which glued a supplier's name to the "TAX INVOICE" heading beside it.
     */
    private static final class Lines extends PDFTextStripper {
        private final StringBuilder out = new StringBuilder();
        private final List<TextPosition> page = new ArrayList<>();

        @Override protected void startPage(PDPage p) { page.clear(); }

        @Override protected void processTextPosition(TextPosition t) { page.add(t); }

        @Override protected void endPage(PDPage p) {
            page.sort(Comparator.comparingInt((TextPosition t) -> -baseline(t)).thenComparingDouble(TextPosition::getXDirAdj));
            TextPosition last = null;
            for (TextPosition t : page) {
                if (last != null && baseline(last) != baseline(t)) out.append('\n');
                else if (last != null && t.getXDirAdj() - last.getXDirAdj() - last.getWidthDirAdj() > t.getWidthOfSpace() / 2 && !last.getUnicode().isBlank() && !t.getUnicode().isBlank()) out.append(' ');
                out.append(t.getUnicode());
                last = t;
            }
            out.append('\n');
        }

        private static int baseline(TextPosition t) { return (int) t.getTextMatrix().getTranslateY(); }
    }
}
