package za.co.handyflow.platform.compliancetender.application.internal.submission;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.multipdf.PDFMergerUtility;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;

/**
 * Opens and merges PDFs (and places JPEG/PNG images onto A4 pages) for a combined submission PDF, using
 * Apache PDFBox 3 (Apache-2.0). It replaces iText 7, whose AGPL licence does not suit a hosted product
 * (ADR-005 decision 4).
 * <p>
 * UNVERIFIED against a real PDFBox run when written: the library could not be downloaded in the authoring
 * session, so the code follows PDFBox 3.0's documented API and is pinned by {@code PdfPackageMergerTest},
 * whose first Maven run is the actual check. Every failure path ends in a {@link PdfHealth} or a
 * {@link PackageMergeException} naming the file, never a bare library exception and never a silently
 * skipped file.
 * <p>
 * Safety rules: a PDF that needs a password to open is refused; a PDF that opens with an empty password but
 * whose owner permissions forbid assembling is refused too (its owner did not allow it to be combined); a
 * file over {@link Limits#maxInputBytes()}, a PDF over {@link Limits#maxPagesPerInput()} pages, a package
 * over {@link Limits#maxTotalPages()} pages and an image over {@link Limits#maxImagePixels()} pixels are
 * refused with a reason. Page size, rotation and crop box of every page are kept. Digital signatures on an
 * input do not survive merging (nothing can preserve them in a combined file).
 */
public final class PdfPackageMerger {

    private PdfPackageMerger() {}

    /** One input to a merge; the file name decides whether it is merged as a PDF or placed as an image. */
    public record Input(String fileName, byte[] content) {}

    public record Inspection(PdfHealth health, Integer pages) {}

    /** What to do to the combined PDF: stamp "Page X of N" on every page, and/or write it with object compression. */
    public record Options(boolean pageNumbers, boolean compress) {
        public static final Options NONE = new Options(false, false);
    }

    /** Hard stops that keep one bad or huge file from exhausting memory. */
    public record Limits(long maxInputBytes, int maxPagesPerInput, int maxTotalPages, long maxImagePixels) {
        public static final Limits DEFAULT = new Limits(100L * 1024 * 1024, 2_000, 5_000, 100_000_000L);
    }

    public record Merged(byte[] pdf, int pages, List<Integer> pagesPerInput) {}

    private static final PDRectangle A4 = PDRectangle.A4;
    private static final float IMAGE_MARGIN = 36f;

    /** Opens the PDF just far enough to say whether it can be merged. Never throws. */
    public static Inspection inspect(byte[] pdf) { return inspect(pdf, Limits.DEFAULT); }

    public static Inspection inspect(byte[] pdf, Limits limits) {
        if (pdf == null || pdf.length == 0 || pdf.length > limits.maxInputBytes()) return new Inspection(PdfHealth.UNREADABLE, null);
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            if (doc.isEncrypted() && !doc.getCurrentAccessPermission().canAssembleDocument()) {
                return new Inspection(PdfHealth.ENCRYPTED, null);
            }
            int pages = doc.getNumberOfPages();
            if (pages < 1 || pages > limits.maxPagesPerInput()) return new Inspection(PdfHealth.UNREADABLE, pages);
            return new Inspection(PdfHealth.OK, pages);
        } catch (InvalidPasswordException e) {
            return new Inspection(PdfHealth.ENCRYPTED, null);
        } catch (Exception | StackOverflowError | OutOfMemoryError e) {
            return new Inspection(PdfHealth.UNREADABLE, null);
        }
    }

    /**
     * Merges in the order given. PDFs are copied page by page, images become one A4 page each. Any other
     * kind is refused with the file's name: originals that are not merged (Word, Excel) must be handled
     * by the caller as separate files, never passed in here.
     */
    public static Merged merge(List<Input> inputs) { return merge(inputs, Options.NONE, Limits.DEFAULT); }

    public static Merged merge(List<Input> inputs, Options options) { return merge(inputs, options, Limits.DEFAULT); }

    public static Merged merge(List<Input> inputs, Options options, Limits limits) {
        List<PDDocument> sources = new ArrayList<>();
        List<Integer> pagesPerInput = new ArrayList<>();
        int total = 0;
        try (PDDocument target = new PDDocument()) {
            PDFMergerUtility merger = new PDFMergerUtility();
            for (Input input : inputs) {
                String name = input.fileName();
                byte[] content = input.content();
                if (content == null || content.length == 0) throw new PackageMergeException(name, "the file is empty", null);
                if (content.length > limits.maxInputBytes()) {
                    throw new PackageMergeException(name, "the file is " + mb(content.length) + " MB, over the " + mb(limits.maxInputBytes()) + " MB limit for merging", null);
                }
                int pages;
                switch (FileKind.of(name)) {
                    case PDF -> {
                        PDDocument source = open(name, content, limits);
                        sources.add(source); // must stay open until the target is saved
                        pages = source.getNumberOfPages();
                        if (total + pages > limits.maxTotalPages()) throw tooManyPages(limits);
                        try {
                            merger.appendDocument(target, source);
                        } catch (IOException | RuntimeException e) {
                            throw new PackageMergeException(name, "the PDF could not be merged (" + e.getMessage() + ")", e);
                        }
                    }
                    case IMAGE -> {
                        if (total + 1 > limits.maxTotalPages()) throw tooManyPages(limits);
                        placeImage(target, name, content, limits);
                        pages = 1;
                    }
                    default -> throw new PackageMergeException(name, "this kind of file is not merged into a PDF; it is kept as an original", null);
                }
                pagesPerInput.add(pages);
                total += pages;
            }
            if (total < 1) throw new PackageMergeException("package", "there is nothing to merge", null);
            if (options.pageNumbers()) stampPageNumbers(target);
            stampInfo(target);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            target.save(out, options.compress() ? CompressParameters.DEFAULT_COMPRESSION : CompressParameters.NO_COMPRESSION);
            return new Merged(out.toByteArray(), total, List.copyOf(pagesPerInput));
        } catch (PackageMergeException e) {
            throw e;
        } catch (Exception | OutOfMemoryError e) {
            throw new PackageMergeException("package", "the combined PDF could not be written (" + e.getMessage() + ")", e);
        } finally {
            for (PDDocument s : sources) {
                try { s.close(); } catch (IOException ignored) { /* nothing left to release */ }
            }
        }
    }

    private static PDDocument open(String fileName, byte[] pdf, Limits limits) {
        PDDocument doc = null;
        try {
            doc = Loader.loadPDF(new RandomAccessReadBuffer(pdf));
            if (doc.isEncrypted() && !doc.getCurrentAccessPermission().canAssembleDocument()) {
                throw new PackageMergeException(fileName, "the PDF is protected and its owner does not allow it to be combined with other files", null);
            }
            int pages = doc.getNumberOfPages();
            if (pages < 1) throw new PackageMergeException(fileName, "the PDF has no pages", null);
            if (pages > limits.maxPagesPerInput()) {
                throw new PackageMergeException(fileName, "the PDF has " + pages + " pages, over the limit of " + limits.maxPagesPerInput() + " for one file", null);
            }
            // The source is decrypted on read; the combined file is written unencrypted.
            if (doc.isEncrypted()) doc.setAllSecurityToBeRemoved(true);
            return doc;
        } catch (PackageMergeException e) {
            closeQuietly(doc);
            throw e;
        } catch (InvalidPasswordException e) {
            closeQuietly(doc);
            throw new PackageMergeException(fileName, "the PDF is password protected", e);
        } catch (Exception | StackOverflowError | OutOfMemoryError e) {
            closeQuietly(doc);
            throw new PackageMergeException(fileName, "the PDF could not be read (" + e.getMessage() + ")", e);
        }
    }

    private static PackageMergeException tooManyPages(Limits limits) {
        return new PackageMergeException("package", "the combined PDF would have more than " + limits.maxTotalPages() + " pages", null);
    }

    /** One A4 page with the image scaled to fit inside the margins, never enlarged beyond its own size ratio. */
    private static void placeImage(PDDocument target, String fileName, byte[] content, Limits limits) {
        checkImageSize(fileName, content, limits);
        try {
            PDImageXObject image = PDImageXObject.createFromByteArray(target, content, fileName);
            float boxW = A4.getWidth() - 2 * IMAGE_MARGIN;
            float boxH = A4.getHeight() - 2 * IMAGE_MARGIN;
            float scale = Math.min(boxW / image.getWidth(), boxH / image.getHeight());
            float w = image.getWidth() * scale;
            float h = image.getHeight() * scale;
            PDPage page = new PDPage(A4);
            target.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(target, page)) {
                // Top-left of the margin box, as a document layout would place it.
                cs.drawImage(image, IMAGE_MARGIN, A4.getHeight() - IMAGE_MARGIN - h, w, h);
            }
        } catch (PackageMergeException e) {
            throw e;
        } catch (Exception e) {
            throw new PackageMergeException(fileName, "the image could not be read (" + e.getMessage() + ")", e);
        }
    }

    /** Reads only the header for the size, so a huge image is refused before it is decoded into memory. */
    private static void checkImageSize(String fileName, byte[] content, Limits limits) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) throw new PackageMergeException(fileName, "the image format is not supported", null);
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > limits.maxImagePixels()) {
                    throw new PackageMergeException(fileName, "the image is " + pixels / 1_000_000 + " megapixels, over the limit for merging", null);
                }
            } finally {
                reader.dispose();
            }
        } catch (PackageMergeException e) {
            throw e;
        } catch (Exception e) {
            throw new PackageMergeException(fileName, "the image could not be read (" + e.getMessage() + ")", e);
        }
    }

    /** "Page X of N" centred on the bottom edge as the reader sees it, small and grey so it never hides content. */
    static void stampPageNumbers(PDDocument target) throws IOException {
        PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
        float size = 8f;
        int total = target.getNumberOfPages();
        for (int i = 0; i < total; i++) {
            PDPage page = target.getPage(i);
            PDRectangle box = page.getCropBox();
            String text = "Page " + (i + 1) + " of " + total;
            float width = font.getStringWidth(text) / 1000f * size;
            float offset = 14f;
            int rotation = ((page.getRotation() % 360) + 360) % 360;
            Matrix at = switch (rotation) {
                case 90 -> Matrix.getRotateInstance(Math.PI / 2, box.getUpperRightX() - offset, box.getLowerLeftY() + (box.getHeight() - width) / 2f);
                case 180 -> Matrix.getRotateInstance(Math.PI, box.getLowerLeftX() + (box.getWidth() + width) / 2f, box.getUpperRightY() - offset);
                case 270 -> Matrix.getRotateInstance(3 * Math.PI / 2, box.getLowerLeftX() + offset, box.getLowerLeftY() + (box.getHeight() + width) / 2f);
                default -> Matrix.getTranslateInstance(box.getLowerLeftX() + (box.getWidth() - width) / 2f, box.getLowerLeftY() + offset);
            };
            try (PDPageContentStream cs = new PDPageContentStream(target, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                cs.beginText();
                cs.setFont(font, size);
                cs.setNonStrokingColor(0.35f);
                cs.setTextMatrix(at);
                cs.showText(text);
                cs.endText();
            }
        }
    }

    /** The combined file says who made it and when; the inputs' own titles and authors are not copied across. */
    private static void stampInfo(PDDocument target) {
        PDDocumentInformation info = new PDDocumentInformation();
        info.setProducer("HandyFlow");
        info.setCreator("HandyFlow");
        info.setCreationDate(Calendar.getInstance());
        target.setDocumentInformation(info);
    }

    private static void closeQuietly(PDDocument doc) {
        if (doc == null) return;
        try { doc.close(); } catch (IOException ignored) { /* nothing left to release */ }
    }

    private static String mb(long bytes) { return String.valueOf(Math.max(1, bytes / (1024 * 1024))); }
}
