package za.co.handyflow.platform.compliancetender.application.internal.submission;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** Builds and reads small PDFs for tests with PDFBox, so no sample files are needed. */
final class PdfTestFiles {

    private PdfTestFiles() {}

    static byte[] plain(int pages) { return sized(pages, PDRectangle.A4, 0); }

    static byte[] sized(int pages, PDRectangle size, int rotation) {
        try (PDDocument doc = new PDDocument()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (int i = 1; i <= pages; i++) {
                PDPage page = new PDPage(size);
                page.setRotation(rotation);
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(font, 12);
                    cs.newLineAtOffset(50, size.getHeight() - 80);
                    cs.showText("Page " + i);
                    cs.endText();
                }
            }
            return save(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** One PDF whose pages have the given sizes in order. */
    static byte[] mixed(PDRectangle... sizes) {
        try (PDDocument doc = new PDDocument()) {
            for (PDRectangle size : sizes) doc.addPage(new PDPage(size));
            return save(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A PDF with no pages at all (PDFBox writes it; some producers do too). */
    static byte[] noPages() {
        try (PDDocument doc = new PDDocument()) {
            return save(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Needs the password "secret" to open. */
    static byte[] userPassword(int pages) { return protect(pages, "owner", "secret", new AccessPermission()); }

    /** Opens without a password; whether it may be assembled is the permission passed in. */
    static byte[] ownerOnly(int pages, boolean allowAssembly) {
        AccessPermission permission = new AccessPermission();
        permission.setCanAssembleDocument(allowAssembly);
        permission.setCanPrint(true);
        return protect(pages, "owner", "", permission);
    }

    private static byte[] protect(int pages, String owner, String user, AccessPermission permission) {
        try (PDDocument doc = Loader.loadPDF(plain(pages))) {
            StandardProtectionPolicy policy = new StandardProtectionPolicy(owner, user, permission);
            policy.setEncryptionKeyLength(128);
            doc.protect(policy);
            return save(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String text(byte[] pdf, int page) {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(page);
            stripper.setEndPage(page);
            return stripper.getText(doc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static PDRectangle pageSize(byte[] pdf, int page) {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return doc.getPage(page - 1).getMediaBox();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static int rotation(byte[] pdf, int page) {
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            return doc.getPage(page - 1).getRotation();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] save(PDDocument doc) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.save(out);
        return out.toByteArray();
    }
}
