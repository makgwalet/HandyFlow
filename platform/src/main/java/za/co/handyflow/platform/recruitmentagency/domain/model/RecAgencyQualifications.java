package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reads a free-text qualification ("BCom Accounting (Honours)", "N6 Engineering", "Matric") as a level from 1 to 7, so a role's
 * minimum can be compared with what a candidate holds. It looks only at the level, never at the field of study, and it answers 0 when
 * it cannot tell, so an unreadable entry is flagged for a person to check instead of being marked down.
 *
 * <p>1 school (matric, grade 12) · 2 certificate, N-level, trade test · 3 diploma, higher or advanced certificate ·
 * 4 degree, advanced diploma · 5 honours, postgraduate diploma · 6 master's · 7 doctorate.
 */
public final class RecAgencyQualifications {
    private RecAgencyQualifications() {}

    public static final String[] LABEL = { "not recorded", "matric", "certificate", "diploma", "degree", "honours or postgraduate diploma", "master's degree", "doctorate" };

    private static final Pattern DOCTORATE = Pattern.compile("\\bdoctor\\w*|\\bphd\\b|\\bd\\.?\\s?phil\\b|\\bd\\.?\\s?tech\\b|\\bdba\\b");
    private static final Pattern MASTERS = Pattern.compile("\\bmaster'?s\\b|\\bmasters\\b|\\bmaster of\\b|\\bmba\\b|\\bm\\.?\\s?phil\\b|\\bm\\.?\\s?(com|sc|tech|eng|ed|a|admin|ba)\\b");
    private static final Pattern POSTGRAD = Pattern.compile("\\bhonou?rs\\b|\\bhons\\b|\\bpostgraduate\\b|\\bpost-graduate\\b|\\bpgce\\b|\\bpgdip\\b|\\bpost graduate\\b");
    private static final Pattern DEGREE = Pattern.compile("\\bbachelor\\w*|\\bdegree\\b|\\bllb\\b|\\badvanced diploma\\b|\\bb\\.?\\s?(com|sc|tech|eng|ed|cur|admin|bus|a|ba|th|pharm)\\b");
    private static final Pattern DIPLOMA = Pattern.compile("\\bdiploma\\b|\\bhigher certificate\\b|\\badvanced certificate\\b|\\bnd\\b|\\bn\\.?\\s?dip\\b");
    private static final Pattern CERTIFICATE = Pattern.compile("\\bcertificate\\b|\\bcertification\\b|\\bn[1-6]\\b|\\btrade test\\b|\\bnqf\\s?[1-5]\\b|\\bcourse\\b|\\bred seal\\b");
    private static final Pattern SCHOOL = Pattern.compile("\\bmatric\\w*|\\bgrade\\s?1[0-2]\\b|\\bnsc\\b|\\bsenior certificate\\b|\\bnational senior\\b|\\bgrade\\s?12\\b");

    /** 1 to 7, or 0 when the text is empty or not recognised. The highest level mentioned wins. */
    public static int level(String text) {
        if (text == null || text.isBlank()) return 0;
        String t = text.toLowerCase(Locale.ROOT).replace('.', ' ').replaceAll("\\s+", " ").trim();
        // dots were dropped so "B.Com" reads as "b com"; patterns allow the optional space
        if (DOCTORATE.matcher(t).find()) return 7;
        if (MASTERS.matcher(t).find()) return 6;
        if (POSTGRAD.matcher(t).find()) return 5;
        if (DEGREE.matcher(t).find()) return 4;
        if (DIPLOMA.matcher(t).find()) return 3;
        if (CERTIFICATE.matcher(t).find()) return 2;
        if (SCHOOL.matcher(t).find()) return 1;
        return 0;
    }

    public static String label(int level) {
        return level < 0 || level >= LABEL.length ? LABEL[0] : LABEL[level];
    }
}
