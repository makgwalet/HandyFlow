package za.co.handyflow.platform.warehousing.application.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds ZPL label text for Zebra-type printers. Pure, no database, no printer connection: the screen offers the text to copy or download.
 * Every piece of text that comes from data is cleaned first, because ZPL treats ^ and ~ as commands: a product description must never be able to inject a command.
 */
public final class WhseZpl {
    private WhseZpl() {}

    public static final int MAX_LABELS = 200;
    public static final int MAX_COPIES = 20;
    public static final int MAX_BARCODE = 40;

    public record Size(int widthMm, int heightMm, int dpmm) {
        int dots(double mm) { return (int) Math.round(mm * dpmm); }
    }

    /** Label size, with defaults. Width 25 to 210 mm, height 20 to 300 mm, 6, 8 or 12 dots per mm (about 150, 200 or 300 dpi). */
    public static Size size(Integer widthMm, Integer heightMm, Integer dpmm, int defaultWidth, int defaultHeight) {
        int w = widthMm == null ? defaultWidth : widthMm, h = heightMm == null ? defaultHeight : heightMm, d = dpmm == null ? 8 : dpmm;
        if (w < 25 || w > 210) throw new IllegalArgumentException("The label width must be between 25 and 210 mm.");
        if (h < 20 || h > 300) throw new IllegalArgumentException("The label height must be between 20 and 300 mm.");
        if (d != 6 && d != 8 && d != 12) throw new IllegalArgumentException("Dots per millimetre must be 6, 8 or 12.");
        return new Size(w, h, d);
    }

    /** Text for printing: no control characters, none of ^ ~ or backslash, one line, trimmed and cut to `max` characters. */
    public static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '^' || c == '~' || c == '\\') continue;
            b.append(Character.isISOControl(c) ? ' ' : c);
        }
        String t = b.toString().replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max).trim() : t;
    }

    /** Text with line breaks kept as ZPL line breaks (at most `lines` lines). */
    public static String cleanLines(String s, int maxPerLine, int lines) {
        if (s == null) return "";
        List<String> out = new ArrayList<>();
        for (String line : s.split("\\r?\\n")) {
            String c = clean(line, maxPerLine);
            if (!c.isEmpty()) out.add(c);
            if (out.size() == lines) break;
        }
        return String.join("\\&", out);
    }

    /** Barcode data: printable ASCII only, none of ^ ~, not empty, at most 40 characters. */
    public static String barcodeData(String s) {
        if (s == null) throw new IllegalArgumentException("There is nothing to put in the barcode.");
        StringBuilder b = new StringBuilder();
        for (char c : s.trim().toCharArray()) {
            if (c < 0x20 || c > 0x7E) throw new IllegalArgumentException("A barcode can only hold plain letters, digits and symbols: \"" + clean(s, 20) + "\" cannot be printed as one.");
            if (c != '^' && c != '~' && c != '\\') b.append(c);
        }
        String r = b.toString();
        if (r.isEmpty()) throw new IllegalArgumentException("There is nothing to put in the barcode.");
        if (r.length() > MAX_BARCODE) throw new IllegalArgumentException("A barcode can hold at most " + MAX_BARCODE + " characters.");
        return r;
    }

    /** For a barcode built from free text (an order reference): anything that is not plain printable ASCII becomes a dash instead of refusing the label. */
    public static String asciiSafe(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : (s == null ? "" : s).toCharArray()) b.append(c < 0x20 || c > 0x7E || c == '^' || c == '~' || c == '\\' ? '-' : c);
        return b.toString();
    }

    private static String open(Size z, int copies) {
        if (copies < 1 || copies > MAX_COPIES) throw new IllegalArgumentException("Copies must be between 1 and " + MAX_COPIES + ".");
        return "^XA^CI28^PW" + z.dots(z.widthMm()) + "^LL" + z.dots(z.heightMm()) + (copies > 1 ? "^PQ" + copies : "") + "\n";
    }

    private static String text(Size z, double xMm, double yMm, double heightMm, double widthMm, int lines, String data) {
        int h = z.dots(heightMm);
        return "^FO" + z.dots(xMm) + "," + z.dots(yMm) + "^A0N," + h + "," + h + "^FB" + z.dots(widthMm) + "," + lines + ",0,L,0^FD" + data + "^FS\n";
    }

    private static String barcode(Size z, double xMm, double yMm, double heightMm, String data) {
        return "^BY2,3," + z.dots(heightMm) + "^FO" + z.dots(xMm) + "," + z.dots(yMm) + "^BCN," + z.dots(heightMm) + ",Y,N,N^FD" + barcodeData(data) + "^FS\n";
    }

    private static final double M = 4; // margin in mm

    public static String location(Size z, String code, String zone, String description, String barcode) {
        double w = z.widthMm() - 2 * M, h = z.heightMm();
        return open(z, 1)
                + text(z, M, M, h * 0.22, w, 1, clean(code, 30))
                + barcode(z, M, M + h * 0.28, h * 0.30, barcode == null || barcode.isBlank() ? code : barcode)
                + text(z, M, h - M - h * 0.12, h * 0.1, w, 1, clean((zone == null ? "" : zone) + (description == null || description.isBlank() ? "" : " " + description), 60))
                + "^XZ\n";
    }

    public static String item(Size z, String clientName, String sku, String description, String barcode, int copies) {
        double w = z.widthMm() - 2 * M, h = z.heightMm();
        return open(z, copies)
                + text(z, M, M, h * 0.16, w, 1, clean(sku, 30))
                + text(z, M, M + h * 0.2, h * 0.1, w, 2, clean(description, 80))
                + barcode(z, M, M + h * 0.42, h * 0.28, barcode == null || barcode.isBlank() ? sku : barcode)
                + text(z, M, h - M - h * 0.1, h * 0.08, w, 1, clean(clientName, 50))
                + "^XZ\n";
    }

    public static String plate(Size z, String plateNumber, String warehouseCode) {
        double w = z.widthMm() - 2 * M, h = z.heightMm();
        return open(z, 1)
                + text(z, M, M, h * 0.08, w, 1, "PALLET")
                + text(z, M, M + h * 0.1, h * 0.12, w, 1, clean(plateNumber, 30))
                + barcode(z, M, M + h * 0.28, h * 0.25, plateNumber)
                + text(z, M, h - M - h * 0.08, h * 0.06, w, 1, clean(warehouseCode, 30))
                + "^XZ\n";
    }

    /** One label per package: who it goes to, which order, which package of how many, and a barcode of the order and package. */
    public static String shipping(Size z, String shipToName, String shipToAddress, String orderReference, int packageNo, int packages, String clientName, Number grossKg) {
        double w = z.widthMm() - 2 * M, h = z.heightMm();
        String ref = orderReference == null || orderReference.isBlank() ? "ORDER" : orderReference;
        String kg = grossKg == null ? "" : "  " + clean(grossKg.toString(), 20) + " kg";
        return open(z, 1)
                + text(z, M, M, h * 0.05, w, 1, "SHIP TO")
                + text(z, M, M + h * 0.07, h * 0.08, w, 1, clean(shipToName, 60))
                + text(z, M, M + h * 0.17, h * 0.06, w, 5, cleanLines(shipToAddress, 60, 5))
                + text(z, M, M + h * 0.50, h * 0.07, w, 1, "Order " + clean(ref, 40))
                + text(z, M, M + h * 0.58, h * 0.09, w, 1, "Package " + packageNo + " of " + packages + kg)
                + barcode(z, M, M + h * 0.70, h * 0.16, asciiSafe(clean(ref, 30)) + "-P" + packageNo)
                + text(z, M, h - M - h * 0.05, h * 0.04, w, 1, "From " + clean(clientName, 50))
                + "^XZ\n";
    }
}
