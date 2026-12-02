package za.co.handyflow.platform.desk.domain.model;

/** Customer satisfaction: a 1 to 5 rating and an optional comment, only once a ticket is resolved or closed. */
public final class DeskCsatRules {

    private DeskCsatRules() {}

    public static final int MAX_COMMENT = 1000;

    public static boolean canRate(String status) {
        return "RESOLVED".equals(status) || "CLOSED".equals(status);
    }

    public static boolean validRating(Integer rating) {
        return rating != null && rating >= 1 && rating <= 5;
    }

    public static String cleanComment(String comment) {
        if (comment == null || comment.isBlank()) return null;
        String c = comment.strip();
        return c.length() > MAX_COMMENT ? c.substring(0, MAX_COMMENT) : c;
    }

    /** Average rating to one decimal place, or null when nobody has rated. */
    public static Double average(long sum, long count) {
        return count == 0 ? null : Math.round(10.0 * sum / count) / 10.0;
    }

    /** Share of ratings that are 4 or 5, as a whole-number percentage, or null when nobody has rated. */
    public static Integer percentSatisfied(long fours, long fives, long count) {
        return count == 0 ? null : (int) Math.round(100.0 * (fours + fives) / count);
    }
}
