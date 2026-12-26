package za.co.handyflow.platform.warehousing.application.internal.documents;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * Code 128 (ISO/IEC 15417) barcodes, code set B, as sharp black-on-white images for the PDFs. Pure Java, so the
 * Warehousing documents no longer need a PDF library's own barcode class.
 *
 * <p>The narrowest bar is never printed thinner than {@value #MIN_MODULE_MM} mm, which a normal hand scanner still reads
 * from a laser or thermal printer. Text too long for that in the space available gives no barcode rather than one that
 * will not scan. The quiet zone is 10 modules a side, as the standard asks.
 */
public final class Code128 {

    private Code128() {}

    static final double MIN_MODULE_MM = 0.19;
    static final double MAX_MODULE_MM = 0.38;
    private static final int QUIET = 10;
    private static final int PIXELS_PER_MODULE = 4;
    private static final int START_B = 104, STOP = 106;

    /** Bar and space widths of each symbol, in symbol order; the last (stop) has seven. */
    private static final String[] WIDTHS = {
            "212222", "222122", "222221", "121223", "121322", "131222", "122213", "122312", "132212", "221213",
            "221312", "231212", "112232", "122132", "122231", "113222", "123122", "123221", "223211", "221132",
            "221231", "213212", "223112", "312131", "311222", "321122", "321221", "312212", "322112", "322211",
            "212123", "212321", "232121", "111323", "131123", "131321", "112313", "132113", "132311", "211313",
            "231113", "231311", "112133", "112331", "132131", "113123", "113321", "133121", "313121", "211331",
            "231131", "213113", "213311", "213131", "311123", "311321", "331121", "312113", "312311", "332111",
            "314111", "221411", "431111", "111224", "111422", "121124", "121421", "141122", "141221", "112214",
            "112412", "122114", "122411", "142112", "142211", "241211", "221114", "413111", "241112", "134111",
            "111242", "121142", "121241", "114212", "124112", "124211", "411212", "421112", "421211", "212141",
            "214121", "412121", "111143", "111341", "131141", "114113", "114311", "411113", "411311", "113141",
            "114131", "311141", "411131", "211412", "211214", "211232", "2331112"};

    /** The text the barcode holds: trimmed, with anything outside plain printable ASCII turned into a dash. */
    public static String printable(String data) {
        if (data == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : data.trim().toCharArray()) b.append(c >= 0x20 && c <= 0x7E ? c : '-');
        return b.toString();
    }

    /** One flag per module, true for a bar, without the quiet zones. */
    static boolean[] modules(String data) {
        String s = printable(data);
        if (s.isEmpty()) throw new IllegalArgumentException("There is nothing to put in the barcode.");
        StringBuilder w = new StringBuilder(WIDTHS[START_B]);
        int sum = START_B;
        for (int i = 0; i < s.length(); i++) {
            int value = s.charAt(i) - 32;
            sum += value * (i + 1);
            w.append(WIDTHS[value]);
        }
        w.append(WIDTHS[sum % 103]).append(WIDTHS[STOP]);
        int total = 0;
        for (int i = 0; i < w.length(); i++) total += w.charAt(i) - '0';
        boolean[] out = new boolean[total];
        int at = 0;
        boolean bar = true;
        for (int i = 0; i < w.length(); i++) {
            for (int k = w.charAt(i) - '0'; k > 0; k--) out[at++] = bar;
            bar = !bar;
        }
        return out;
    }

    /** Printed width including quiet zones, or 0 when it cannot be printed readably within {@code maxWidthMm}. */
    public static double widthMm(String data, double maxWidthMm) {
        if (printable(data).isEmpty()) return 0;
        int n = modules(data).length + 2 * QUIET;
        double module = Math.min(MAX_MODULE_MM, maxWidthMm / n);
        return module < MIN_MODULE_MM ? 0 : module * n;
    }

    /** The white margin the barcode needs on each side, at that width. */
    static double quietMm(String data, double maxWidthMm) {
        return widthMm(data, maxWidthMm) * QUIET / (modules(data).length + 2 * QUIET);
    }

    /** The barcode as a PNG data URI for an {@code img} tag, or null when it does not fit readably. */
    public static String dataUri(String data, double maxWidthMm) {
        if (widthMm(data, maxWidthMm) == 0) return null;
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png(data));
    }

    static byte[] png(String data) {
        boolean[] m = modules(data);
        int width = (m.length + 2 * QUIET) * PIXELS_PER_MODULE, height = 80;
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY);
        for (int x = 0; x < width; x++) {
            int i = x / PIXELS_PER_MODULE - QUIET;
            int rgb = i >= 0 && i < m.length && m[i] ? 0x000000 : 0xFFFFFF;
            for (int y = 0; y < height; y++) img.setRGB(x, y, rgb);
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Could not write the barcode image", e);
        }
    }
}
