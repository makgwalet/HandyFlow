package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.util.List;

/** Rules for tie-outs and tick marks. Pure, so tested without Spring or a database. A tie-out compares two figures; it does not decide whether a difference matters. */
public final class TieOutRules {

    private TieOutRules() {}

    public static final String AGREES = "AGREES";
    public static final String EXPLAINED = "EXPLAINED";
    public static final String UNEXPLAINED = "UNEXPLAINED";

    public record Summary(int agree, int explained, int unexplained) {}

    public static String tickProblem(String symbol, String meaning) {
        if (symbol == null || symbol.isBlank()) return "Give the tick mark a symbol";
        if (symbol.trim().length() > 4) return "A symbol is 4 characters at most";
        if (symbol.trim().chars().anyMatch(Character::isWhitespace)) return "A symbol cannot contain spaces";
        if (meaning == null || meaning.isBlank()) return "Say what the tick mark means";
        if (meaning.length() > 1000) return "The meaning is too long (1 000 characters at most)";
        return null;
    }

    public static String bodyProblem(String description, String labelA, BigDecimal amountA, String labelB, BigDecimal amountB, String explanation) {
        if (description == null || description.isBlank()) return "Say what is being tied out";
        if (description.length() > 2000) return "The description is too long (2 000 characters at most)";
        if (labelA == null || labelA.isBlank() || labelB == null || labelB.isBlank()) return "Name both sources";
        if (labelA.trim().length() > 200 || labelB.trim().length() > 200) return "A source name is too long (200 characters at most)";
        if (amountA == null || amountB == null) return "Enter both amounts";
        if (explanation != null && explanation.length() > 5000) return "The explanation is too long (5 000 characters at most)";
        return null;
    }

    public static BigDecimal difference(BigDecimal a, BigDecimal b) { return a.subtract(b); }

    /** Agrees when the figures are equal; otherwise explained once the explanation is written. */
    public static String state(BigDecimal a, BigDecimal b, String explanation) {
        if (a.compareTo(b) == 0) return AGREES;
        return explanation != null && !explanation.isBlank() ? EXPLAINED : UNEXPLAINED;
    }

    public static Summary summarise(List<String> states) {
        int ag = 0, ex = 0, un = 0;
        for (String s : states) { if (AGREES.equals(s)) ag++; else if (EXPLAINED.equals(s)) ex++; else un++; }
        return new Summary(ag, ex, un);
    }
}
