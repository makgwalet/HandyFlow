package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class PhotoPrepTest {
    private static byte[] png(int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) img.setRGB(x, y, 0x80FF0000);   // half transparent red
        var bos = new ByteArrayOutputStream(); ImageIO.write(img, "png", bos); return bos.toByteArray();
    }

    @Test void large_picture_is_scaled_and_saved_as_jpeg() throws Exception {
        var r = PhotoPrep.prepare(png(3200, 1600));
        assertEquals(1600, r.width()); assertEquals(800, r.height());
        assertEquals((byte) 0xFF, r.jpeg()[0]); assertEquals((byte) 0xD8, r.jpeg()[1]);        // JPEG start
        BufferedImage back = ImageIO.read(new ByteArrayInputStream(r.jpeg()));
        assertEquals(1600, back.getWidth());
    }

    @Test void small_picture_is_not_enlarged() throws Exception {
        var r = PhotoPrep.prepare(png(300, 200));
        assertEquals(300, r.width()); assertEquals(200, r.height());
    }

    @Test void junk_is_refused() {
        assertThrows(PhotoPrep.BadImage.class, () -> PhotoPrep.prepare("not a picture".getBytes()));
        assertThrows(PhotoPrep.BadImage.class, () -> PhotoPrep.prepare(new byte[0]));
    }
}
