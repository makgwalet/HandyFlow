package za.co.handyflow.platform.security.application.internal.documents;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Map;

/**
 * QR codes for checkpoint labels, drawn with ZXing (Apache 2.0) instead of iText.
 *
 * <p>Error correction is Q (about 25% of the code can be damaged and it still scans), which suits labels that live
 * outdoors and get scuffed. The quiet zone is 4 modules, as the QR standard asks. Each module is drawn as a block of
 * whole pixels, so edges stay sharp however the PDF scales the image.
 */
public final class QrCodes {

    private QrCodes() {}

    private static final int QUIET_ZONE = 4;

    /** A square PNG of the code, at least {@code minPixels} wide. */
    public static byte[] png(String payload, int minPixels) {
        BitMatrix m;
        try {
            m = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 0, 0,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.Q,
                           EncodeHintType.MARGIN, QUIET_ZONE,
                           EncodeHintType.CHARACTER_SET, "UTF-8"));
        } catch (WriterException e) {
            throw new IllegalArgumentException("Could not encode the QR code", e);
        }
        int modules = m.getWidth();
        int scale = Math.max(1, (int) Math.ceil(minPixels / (double) modules));
        int size = modules * scale;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_BYTE_BINARY);
        int white = 0xFFFFFF, black = 0x000000;
        for (int y = 0; y < modules; y++) {
            for (int x = 0; x < modules; x++) {
                int rgb = m.get(x, y) ? black : white;
                for (int dy = 0; dy < scale; dy++)
                    for (int dx = 0; dx < scale; dx++)
                        img.setRGB(x * scale + dx, y * scale + dy, rgb);
            }
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the QR image", e);
        }
    }

    /** The same PNG as a data URI, ready for an {@code img} tag. */
    public static String dataUri(String payload, int minPixels) {
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png(payload, minPixels));
    }
}
