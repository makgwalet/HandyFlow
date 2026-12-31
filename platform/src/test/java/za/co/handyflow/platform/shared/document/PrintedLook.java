package za.co.handyflow.platform.shared.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Compares a printed document with what the earlier one said and with its approved picture.
 * {@code resources/documents/old-words/<key>.txt} holds the words the iText version printed for the same invented data. Never regenerate it to
 * make a test pass: a difference is a change of wording, which the owner (and a practitioner, for clinical papers) approves first.
 * {@code resources/documents/look/<key>.png} is page one. After an approved change of look, copy the new picture from {@code target/look}.
 */
public final class PrintedLook {

    private PrintedLook() {}

    private static final int DPI = 60;

    public static String text(byte[] pdf) {
        try (PDDocument d = Loader.loadPDF(pdf)) {
            PDFTextStripper s = new PDFTextStripper();
            s.setSortByPosition(true);
            return s.getText(d);
        } catch (Exception e) { throw new AssertionError(e); }
    }

    public static int pages(byte[] pdf) {
        try (PDDocument d = Loader.loadPDF(pdf)) { return d.getNumberOfPages(); } catch (Exception e) { throw new AssertionError(e); }
    }

    /** The words without the page number, in no particular order: the layout may move them, never lose or change one. */
    public static List<String> words(String text) {
        List<String> w = new ArrayList<>(Arrays.asList(text.replaceAll("Page \\d+ of \\d+", " ").trim().split("\\s+")));
        w.sort(null);
        return w;
    }

    public static void sameWordsAsBefore(String key, byte[] pdf) {
        assertEquals(words(new String(resource("old-words/" + key + ".txt"), StandardCharsets.UTF_8)), words(text(pdf)), key + ": the words differ from the earlier document");
    }

    /** At most one point in a hundred may differ clearly, which allows for the anti-aliasing of another machine and not for a moved line. */
    public static void looksAsApproved(String key, byte[] pdf) {
        try (PDDocument d = Loader.loadPDF(pdf)) {
            BufferedImage now = new PDFRenderer(d).renderImageWithDPI(0, DPI, ImageType.GRAY);
            Path out = Path.of("target", "look");
            Files.createDirectories(out);
            ImageIO.write(now, "png", new File(out.toFile(), key + ".png"));
            BufferedImage was = ImageIO.read(new java.io.ByteArrayInputStream(resource("look/" + key + ".png")));
            assertEquals(was.getWidth() + "x" + was.getHeight(), now.getWidth() + "x" + now.getHeight(), key);
            long different = 0;
            for (int y = 0; y < was.getHeight(); y++) for (int x = 0; x < was.getWidth(); x++)
                if (Math.abs((was.getRGB(x, y) & 0xFF) - (now.getRGB(x, y) & 0xFF)) > 64) different++;
            double share = 100.0 * different / (was.getWidth() * (long) was.getHeight());
            assertTrue(share <= 1.0, key + ": " + share + "% of the picture changed; compare target/look/" + key + ".png with the approved one");
        } catch (java.io.IOException e) { throw new AssertionError(e); }
    }

    /** An entity with the given fields set, for data that only the database normally builds. */
    public static <T> T entity(Class<T> type, Object... fieldsAndValues) {
        try {
            Constructor<T> c = type.getDeclaredConstructor();
            c.setAccessible(true);
            T t = c.newInstance();
            for (int i = 0; i < fieldsAndValues.length; i += 2) {
                Class<?> k = type;
                Field f = null;
                while (f == null && k != null) { try { f = k.getDeclaredField((String) fieldsAndValues[i]); } catch (NoSuchFieldException e) { k = k.getSuperclass(); } }
                assertNotNull(f, type.getSimpleName() + " has no field " + fieldsAndValues[i]);
                f.setAccessible(true);
                f.set(t, fieldsAndValues[i + 1]);
            }
            return t;
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    /** A small picture as a data URI, standing in for a company's logo. */
    public static String logo() { return "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(resource("logo.png")); }

    private static byte[] resource(String name) {
        try (InputStream in = PrintedLook.class.getResourceAsStream("/documents/" + name)) {
            assertNotNull(in, "src/test/resources/documents/" + name + " is missing");
            return in.readAllBytes();
        } catch (java.io.IOException e) { throw new AssertionError(e); }
    }
}
