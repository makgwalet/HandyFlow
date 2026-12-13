package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Site diary rules for the richer record: hours lost and why, and labour by trade. Pure, so they can be tested. */
public final class DiaryRules {
    private DiaryRules() {}

    public static final Set<String> DELAY_CAUSES = Set.of("WEATHER", "CLIENT", "DESIGN", "MATERIALS", "PLANT", "ACCESS", "LABOUR", "OTHER");

    public record Trade(String name, int count) {}

    /** Hours lost in the day: none given is fine; otherwise 0 to 24, and a cause when more than 0. Returns the problem or null. */
    public static String delayProblem(BigDecimal lostHours, String cause) {
        if (cause != null && !cause.isBlank() && !DELAY_CAUSES.contains(cause.trim().toUpperCase())) return "Choose a delay cause from the list";
        if (lostHours == null) return null;
        if (lostHours.signum() < 0 || lostHours.compareTo(BigDecimal.valueOf(24)) > 0) return "Hours lost must be between 0 and 24";
        if (lostHours.signum() > 0 && (cause == null || cause.isBlank())) return "Say why the hours were lost";
        return null;
    }

    /** One trade per line, "Bricklayers: 6". Returns the trades read, or null and sets nothing when a line is not in that form. */
    public static List<Trade> trades(String text) {
        List<Trade> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String raw : text.split("\\R")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            int i = line.lastIndexOf(':');
            if (i <= 0 || i == line.length() - 1) return null;
            String name = line.substring(0, i).trim();
            String n = line.substring(i + 1).trim();
            if (name.isEmpty() || !n.matches("\\d{1,4}")) return null;
            out.add(new Trade(name, Integer.parseInt(n)));
        }
        return out;
    }

    public static String tradeProblem(String text) {
        return trades(text) == null ? "Write labour by trade one per line, like \"Bricklayers: 6\"" : null;
    }

    public static int tradeTotal(String text) {
        List<Trade> t = trades(text);
        return t == null ? 0 : t.stream().mapToInt(Trade::count).sum();
    }

    /** A gentle warning (never blocks): the trades add up to a different number than the headcount. Null when fine or no trades. */
    public static String headcountWarning(int workersPresent, String tradesText) {
        List<Trade> t = trades(tradesText);
        if (t == null || t.isEmpty()) return null;
        int total = tradeTotal(tradesText);
        return total == workersPresent ? null : "The trades add up to " + total + " but " + workersPresent + " workers are recorded";
    }
}
