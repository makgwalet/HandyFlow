package za.co.handyflow.platform.property.domain.model;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Makes an uploaded photo safe and small: decoded, scaled so the long side is at most {@link #MAX_SIDE}, flattened onto white and re-saved as JPEG.
 * Re-encoding drops everything else in the file (EXIF location, camera data, anything hidden after the image).
 */
public final class PhotoPrep {

    private PhotoPrep() {}

    public static final int MAX_SIDE = 1600;
    public static final int MAX_PIXELS = 40_000_000;   // refuse a decompression bomb before decoding it
    public static final float QUALITY = 0.82f;

    public static final class BadImage extends RuntimeException { public BadImage(String m) { super(m); } }

    public record Result(byte[] jpeg, int width, int height) {}

    public static Result prepare(byte[] original) {
        BufferedImage src;
        try {
            var in = ImageIO.createImageInputStream(new ByteArrayInputStream(original));
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new BadImage("That is not a picture we can read. Use a JPEG or PNG photo.");
            var reader = readers.next();
            reader.setInput(in);
            long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
            if (pixels > MAX_PIXELS) { reader.dispose(); throw new BadImage("That picture is too large."); }
            src = reader.read(0);
            reader.dispose();
        } catch (IOException | RuntimeException e) {
            if (e instanceof BadImage b) throw b;
            throw new BadImage("That picture could not be read.");
        }
        if (src == null || src.getWidth() < 1 || src.getHeight() < 1) throw new BadImage("That picture could not be read.");
        int w = src.getWidth(), h = src.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(w, h));
        int nw = Math.max(1, (int) Math.round(w * scale)), nh = Math.max(1, (int) Math.round(h * scale));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE); g.fillRect(0, 0, nw, nh);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, nw, nh, null);
        } finally { g.dispose(); }
        try {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam p = writer.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT); p.setCompressionQuality(QUALITY);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (var ios = new MemoryCacheImageOutputStream(bos)) { writer.setOutput(ios); writer.write(null, new IIOImage(out, null, null), p); }
            writer.dispose();
            return new Result(bos.toByteArray(), nw, nh);
        } catch (IOException e) { throw new BadImage("That picture could not be saved."); }
    }
}
