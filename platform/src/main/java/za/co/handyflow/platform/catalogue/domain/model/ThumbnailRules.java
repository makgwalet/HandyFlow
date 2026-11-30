package za.co.handyflow.platform.catalogue.domain.model;

/** Sizes for picture thumbnails. A thumbnail never makes a picture bigger, and a picture too large to open safely is sent as it is. */
public final class ThumbnailRules {
    private ThumbnailRules() {}

    public static final int DEFAULT = 240, MIN = 32, MAX = 800;
    /** Pictures with more pixels than this are not decoded (a small file can hold a huge picture). */
    public static final long MAX_PIXELS = 40_000_000L;

    /** The long edge to use for a requested size: the default when missing, otherwise kept between {@link #MIN} and {@link #MAX}. */
    public static int size(Integer requested) {
        if (requested == null || requested <= 0) return DEFAULT;
        return Math.max(MIN, Math.min(MAX, requested));
    }

    /** True when the picture is small enough to open and big enough to need shrinking to {@code size}. */
    public static boolean worthScaling(int width, int height, int size) {
        if (width <= 0 || height <= 0) return false;
        if ((long) width * height > MAX_PIXELS) return false;
        return Math.max(width, height) > size;
    }

    /** The new width and height with the long edge at {@code size} and the shape kept; each side at least 1. */
    public static int[] scaled(int width, int height, int size) {
        double f = (double) size / Math.max(width, height);
        return new int[]{Math.max(1, (int) Math.round(width * f)), Math.max(1, (int) Math.round(height * f))};
    }

    /** "png" keeps transparency; everything else is sent as "jpeg". */
    public static String format(String contentType) {
        return "image/png".equalsIgnoreCase(contentType) ? "png" : "jpeg";
    }

    public static boolean isPicture(String contentType) {
        return "image/png".equalsIgnoreCase(contentType) || "image/jpeg".equalsIgnoreCase(contentType);
    }
}
