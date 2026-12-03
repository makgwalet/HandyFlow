package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyCvTextExtractorTest {

    private final RecruitmentAgencyCvTextExtractor extractor = new RecruitmentAgencyCvTextExtractor();

    @Test
    void readsAPdf() throws Exception {
        byte[] pdf;
        try (PDDocument doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (var cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 700);
                cs.showText("Thabo Mokoena");
                cs.endText();
            }
            doc.save(out);
            pdf = out.toByteArray();
        }
        assertThat(extractor.extract(pdf, "cv.pdf", "application/pdf")).contains("Thabo Mokoena");
    }

    @Test
    void readsAWordFile() throws Exception {
        byte[] docx;
        try (XWPFDocument doc = new XWPFDocument(); var out = new ByteArrayOutputStream()) {
            doc.createParagraph().createRun().setText("Sipho Dlamini");
            doc.write(out);
            docx = out.toByteArray();
        }
        assertThat(extractor.extract(docx, "cv.docx", "application/octet-stream")).contains("Sipho Dlamini");
    }

    @Test
    void anythingElseOrDamagedGivesNull() {
        assertThat(extractor.extract(new byte[]{1, 2, 3}, "cv.doc", "application/msword")).isNull();
        assertThat(extractor.extract(new byte[]{1, 2, 3}, "cv.pdf", "application/pdf")).isNull();
        assertThat(extractor.extract(null, "cv.pdf", "application/pdf")).isNull();
        assertThat(extractor.extract(new byte[0], "cv.pdf", "application/pdf")).isNull();
    }
}
